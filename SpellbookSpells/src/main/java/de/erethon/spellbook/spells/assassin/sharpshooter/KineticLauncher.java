package de.erethon.spellbook.spells.assassin.sharpshooter;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import de.erethon.spellbook.utils.SafeLanding;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.FluidCollisionMode;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * An anchor of light on a cable. It holds in blocks and enemies, and the caster swings towards it: what speed they had stays,
 * and where they look bends the way. Jumping or pressing again lets go and keeps the speed, with more of it right at the
 * lowest point. Whoever is in the way gets a kick that throws them off balance and bounces the caster up.
 */
public class KineticLauncher extends SharpshooterBaseSpell implements MovementSkill, Recastable {

    private static final double HOOK_SPEED = 7;
    private static final double BODY_SIZE = 0.5;
    private static final int LONGEST_PULL = 50;
    private static final int STUCK_TICKS = 4;
    private static final double START_SPEED = 0.55;
    /** What the cable adds in a tick, and what stays of the speed. */
    private static final double TENSION = 0.16;
    private static final double DRAG = 0.96;
    private static final double WEIGHT = 0.05;
    private static final int LOWEST_TICKS = 5;
    private static final int KICK_FROM = 3;

    private final double pullSpeed = data.getDouble("pullSpeed", 1.5);
    private final double steering = data.getDouble("steering", 0.3);
    private final double arrivalDistance = data.getDouble("arrivalDistance", 1.9);
    private final double arrivalHop = data.getDouble("arrivalHop", 0.6);
    private final double releaseBoost = data.getDouble("releaseBoost", 1.35);
    private final double kickDamage = data.getDouble("kickDamage", 1);
    private final double kickBounce = data.getDouble("kickBounce", 0.75);

    private Vector anchor;
    private Vector face;
    private LivingEntity hooked;
    private Location claw;
    private SkillProp hook;
    private ItemDisplay tether;
    private ItemDisplay twist;
    private Vector velocity = new Vector();
    private Vector lastPosition;
    private double cable;
    private int pullTicks = -1;
    private int stuckTicks;
    private int lowestAt = -1000;
    private boolean jumpHeld;
    private boolean released;

    public KineticLauncher(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = LONGEST_PULL + 20;
    }

    @Override
    public boolean isActing() {
        return !released;
    }

    @Override
    protected boolean onPrecast() {
        if (!super.onPrecast()) return false;
        Location eye = caster.getEyeLocation();
        RayTraceResult hit = eye.getWorld().rayTrace(eye, eye.getDirection(), range, FluidCollisionMode.NEVER, true, BODY_SIZE,
                entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living));
        if (hit == null) {
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_TARGET_BLOCK);
            return false;
        }
        anchor = hit.getHitPosition();
        hooked = hit.getHitEntity() instanceof LivingEntity enemy ? enemy : null;
        face = hit.getHitBlockFace() == null || hooked != null ? new Vector() : hit.getHitBlockFace().getDirection();
        return true;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location tip = SharpshooterBasicAttack.seekerTip(caster);
        Vector way = anchor.clone().subtract(tip.toVector());
        claw = tip.clone();
        hook = model("kinetic_anchor", claw, 1);
        hook.turn(way);
        Vector ahead = tip.toVector().add(way.clone().normalize());
        tether = trackVfx(SkillModel.beam(look, tip, ahead, SharpshooterBasicAttack.THEME, "beam", 0.12f));
        twist = trackVfx(SkillModel.beam(look, tip, ahead, SharpshooterBasicAttack.THEME, "beam_twist", 0.3f));
        SkillModel.ring(look, tip, way, SharpshooterBasicAttack.THEME, 0.15f, 1.1f, 6);
        SkillSound.play(caster, "sharpshooter/hook", 1f, 1f);
        fly();
        return true;
    }

    @Override
    public boolean recast() {
        if (released || shouldRemove()) return false;
        if (pullTicks >= 0) letGo();
        return true;
    }

    @Override
    public Recast recastState() {
        if (released || shouldRemove()) return Recast.OVER;
        return pullTicks < 0 ? Recast.SOON : Recast.READY;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (released) return;
        if (hooked != null) {
            if (!hooked.isValid() || hooked.isDead() || hooked.getWorld() != caster.getWorld()) {
                letGo();
                return;
            }
            anchor = middle(hooked).toVector();
        }
        if (pullTicks < 0) fly();
        else pull();
        if (released) return;
        Vector hand = SharpshooterBasicAttack.seekerTip(caster).toVector();
        SkillModel.stretch(tether, hand, claw.toVector(), 0.12f);
        SkillModel.stretch(twist, hand, claw.toVector(), 0.3f);
    }

    private void fly() {
        Vector way = anchor.clone().subtract(claw.toVector());
        if (way.length() > HOOK_SPEED) {
            claw.add(way.normalize().multiply(HOOK_SPEED));
        } else {
            claw.set(anchor.getX(), anchor.getY(), anchor.getZ());
            latch();
        }
        hook.move(claw);
    }

    private void latch() {
        pullTicks = 0;
        jumpHeld = isJumpPressed();
        lastPosition = caster.getLocation().toVector();
        Vector way = toAnchor(lastPosition);
        cable = way.length();
        // What the server knows of a player is old, so their last step counts.
        velocity = lastStep();
        velocity.add(way.normalize().multiply(START_SPEED));
        if (caster.isOnGround()) velocity.setY(Math.max(velocity.getY(), 0.35));
        caster.setVelocity(velocity);
        hook.play("bite", 7, "hold");
        Location at = anchor.toLocation(caster.getWorld());
        SkillSound.play(at, "sharpshooter/latch", 1.2f, 1f);
        SkillSound.play(caster, "sharpshooter/fling", 0.8f, 1f);
        SkillModel.ring(look, at, face, SharpshooterBasicAttack.THEME, 0.2f, 1.8f, 8);
        SkillModel.scatter(look, at, face, SharpshooterBasicAttack.THEME, "shard", 8, 1.6, 0.8, 0.4f, 9);
        SafeLanding.grant(caster);
    }

    private Vector lastStep() {
        if (!(caster instanceof Player)) return caster.getVelocity();
        Vector run = walkInput().multiply(0.25);
        return run.setY(caster.isOnGround() ? 0 : caster.getVelocity().getY());
    }

    private boolean isJumpPressed() {
        return caster instanceof Player player && player.getCurrentInput().isJump();
    }

    private Vector toAnchor(Vector position) {
        return anchor.clone().add(face.clone().multiply(0.6)).subtract(position).subtract(new Vector(0, 0.9, 0));
    }

    private void pull() {
        Vector position = caster.getLocation().toVector();
        Vector way = toAnchor(position);
        double left = way.length();
        boolean stuck = pullTicks > 3 && position.distanceSquared(lastPosition) < 0.02;
        stuckTicks = stuck ? stuckTicks + 1 : 0;
        pullTicks++;
        if (kicked(position)) return;
        boolean jump = isJumpPressed();
        if (jump && !jumpHeld) {
            letGo();
            return;
        }
        jumpHeld = jump;
        // An enemy is reached with a kick, which looks for them on its own.
        if (hooked == null && left <= arrivalDistance + velocity.length() * 0.4) {
            release(way.normalize().multiply(0.45).setY(0).add(new Vector(0, arrivalHop, 0)), 1);
            return;
        }
        if (pullTicks > LONGEST_PULL || stuckTicks >= STUCK_TICKS) {
            release(new Vector(0, 0.35, 0), 0.8f);
            return;
        }
        way.multiply(1 / Math.max(0.01, left));
        boolean fell = velocity.getY() < -0.05;
        velocity.multiply(DRAG).add(way.clone().multiply(TENSION)).add(new Vector(0, -WEIGHT, 0))
                .add(caster.getEyeLocation().getDirection().multiply(steering * TENSION));
        // The cable gets shorter, but never longer: whatever would stretch it turns the caster around the anchor.
        if (left >= cable && velocity.dot(way) < 0) velocity.subtract(way.clone().multiply(velocity.dot(way)));
        cable = Math.min(cable, left);
        if (velocity.length() > pullSpeed) velocity.normalize().multiply(pullSpeed);
        caster.setVelocity(velocity);
        caster.setFallDistance(0);
        lastPosition = position;
        if (fell && velocity.getY() >= -0.05) {
            lowestAt = pullTicks;
            SkillSound.playTo(caster, "sharpshooter/ready", 0.6f, 0.8f);
            SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), velocity, SharpshooterBasicAttack.THEME, 0.5f, 2.2f, 7);
        } else if (pullTicks % 4 == 0) {
            SkillModel.ring(look, caster.getLocation().add(0, 1, 0), velocity, SharpshooterBasicAttack.THEME, 0.5f, 1.5f, 6);
        }
    }

    private boolean kicked(Vector position) {
        if (pullTicks < KICK_FROM && hooked == null) return false;
        Vector ahead = position.clone().add(velocity);
        for (LivingEntity enemy : swept(position, ahead, 1)) {
            kick(enemy);
            return true;
        }
        return false;
    }

    private void kick(LivingEntity enemy) {
        Vector way = velocity.clone().setY(0);
        if (way.lengthSquared() < 0.01) way = forward();
        way.normalize();
        caster.swingMainHand();
        boolean hurt = deal(enemy, Spellbook.getVariedDamage(caster.getAttribute(Attribute.ADVANTAGE_PHYSICAL).getValue() * kickDamage, caster, true),
                PDamageType.PHYSICAL);
        if (hurt) {
            BossControl.apply(caster, enemy, 30);
            impact(enemy, way, Impact.HEAVY);
            openings().throwOff(caster, enemy);
        }
        SkillModel.ring(look, middle(enemy), way, SharpshooterBasicAttack.THEME, 0.4f, 3f, 8);
        SkillModel.scatter(look, middle(enemy), way, SharpshooterBasicAttack.THEME, "shard", 9, 2, 0.6, 0.5f, 9);
        SkillSound.play(enemy, "sharpshooter/slam", 1f, 1.25f);
        Combo.note(caster, KineticLauncher.class);
        SharpshooterBasicAttack attack = SharpshooterBasicAttack.of(caster);
        if (attack != null) attack.refreshGlide();
        release(way.multiply(-0.3).setY(kickBounce), 1.4f);
    }

    /** Keeps the speed. At the lowest point of the swing there is the most to keep, and a bit on top. */
    private void letGo() {
        boolean lowest = pullTicks - lowestAt <= LOWEST_TICKS;
        Vector speed = velocity.clone().multiply(lowest ? releaseBoost : 1.05).add(new Vector(0, lowest ? 0.35 : 0.22, 0));
        if (lowest) SkillSound.playTo(caster, "impact/link", 0.8f, 1.2f);
        release(speed, lowest ? 1.5f : 1.25f);
    }

    private void release(Vector speed, float pitch) {
        released = true;
        caster.setVelocity(speed);
        SafeLanding.grant(caster);
        SkillSound.play(caster, "sharpshooter/fling", 1f, pitch);
        SkillModel.ring(look, caster.getLocation().add(0, 0.6, 0), speed, SharpshooterBasicAttack.THEME, 0.4f, 2.2f, 8);
        endSpell();
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Math.round(caster.getAttribute(Attribute.ADVANTAGE_PHYSICAL).getValue() * kickDamage), VALUE_COLOR));
        placeholderNames.add("kick");
    }
}
