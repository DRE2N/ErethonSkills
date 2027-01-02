package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.spellbook.spells.vfx.LooseProp;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SafeLanding;
import de.erethon.spellbook.utils.SpellbookCommonMessages;
import de.erethon.spellbook.utils.SpellbookFeedback;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.List;

/**
 * A thrown dagger that sticks in what it hits and marks enemies. Pressing again soon takes the caster to it, with a slash
 * at the enemy it is in. The echo throws one as well, to where the caster aims.
 */
public class DaggerThrow extends ShadowBaseSpell implements Recastable {

    private static final double HIT_SIZE = 0.35;

    private static final int SLASH_TICKS = 1;

    private final double speed = Math.max(0.3, data.getDouble("speed", 3.2));
    private final double echoDamageMultiplier = data.getDouble("echoDamageMultiplier", 0.6);
    private final int blinkWindow = data.getInt("blinkWindow", 30);
    private final int blinkEnergy = data.getInt("blinkEnergy", 10);
    private final double blinkMultiplier = data.getDouble("blinkMultiplier", 0.5);
    private final int markTicks = duration * 20;
    private final List<Dagger> daggers = new ArrayList<>();
    private Dagger own;
    private String token;
    private static final double MARK_SIZE = 0.8;
    private static final int PLUNGE_TICKS = 6;
    private SkillProp mark;
    private int markedUntil;
    /** Where the own dagger sticks, and in whom if it met somebody. */
    private Location stuck;
    private Vector flight;
    private LivingEntity stuckIn;
    private int blinkUntil;
    private boolean asked;
    private boolean blinked;
    private int slashAt = -1;

    public DaggerThrow(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = (int) Math.ceil(range / speed) + blinkWindow + 3;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location eye = caster.getEyeLocation();
        LivingEntity help = caster instanceof Player ? null : aimed(range, 3);
        Vector direction = help != null ? middle(help).subtract(eye).toVector().normalize() : eye.getDirection();
        own = new Dagger(eye.clone().add(direction.clone().multiply(0.6)).add(0, -0.15, 0), direction, 1);
        daggers.add(own);
        caster.swingMainHand();
        SkillSound.play(caster, "shadow/throw", 0.9f, 1.1f);
        LivingEcho echo = LivingEcho.of(caster);
        if (echo != null) {
            Vector point = aimPoint(eye, direction);
            echo.face(point);
            echo.swing(null);
            Location from = echo.eye().add(0, -0.15, 0);
            Vector way = point.subtract(from.toVector());
            if (way.lengthSquared() > 0.5) {
                daggers.add(new Dagger(from, way.normalize(), echoDamageMultiplier));
                SkillSound.play(from, "shadow/throw", 0.7f, 0.9f);
            }
        }
        // It leaves the hand in the tick of the press.
        daggers.removeIf(Dagger::fly);
        return true;
    }

    private Vector aimPoint(Location eye, Vector direction) {
        RayTraceResult hit = eye.getWorld().rayTrace(eye, direction, range, FluidCollisionMode.NEVER, true, HIT_SIZE,
                entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living));
        return hit == null ? eye.toVector().add(direction.clone().multiply(range)) : hit.getHitPosition();
    }

    @Override
    public boolean recast() {
        if (!canBlink()) return false;
        asked = true;
        return true;
    }

    @Override
    public Recast recastState() {
        return canBlink() ? Recast.READY : Recast.OVER;
    }

    private boolean canBlink() {
        if (own == null || blinked || asked || caster.getEnergy() < blinkEnergy) return false;
        if (daggers.contains(own)) return true;
        return stuck != null && currentTicks <= blinkUntil && (stuckIn == null || isThere(stuckIn));
    }

    private boolean isThere(LivingEntity enemy) {
        return enemy.isValid() && !enemy.isDead() && enemy.getWorld() == caster.getWorld();
    }

    @Override
    protected void onTick() {
        super.onTick();
        daggers.removeIf(Dagger::fly);
        // Pressed in flight, the caster follows when it sticks.
        if (asked && !blinked && !daggers.contains(own)) {
            if (stuck == null || stuckIn != null && !isThere(stuckIn)) asked = false;
            else blink();
        }
        if (currentTicks == slashAt) slash();
        tickMark();
        if (target == null && daggers.isEmpty() && currentTicks > slashAt && (stuck == null || blinked || currentTicks > blinkUntil)) endSpell();
    }

    private void blink() {
        Location place = blinkPlace();
        if (place == null) {
            // The dagger still sticks, and the enemy may walk to where there is room.
            asked = false;
            SpellbookFeedback.send(caster, SpellbookCommonMessages.NO_ROOM);
            return;
        }
        blinked = true;
        caster.removeEnergy(blinkEnergy);
        Location here = caster.getLocation();
        SkillModel.flash(look, middle(caster), place.toVector().add(new Vector(0, 1, 0)), THEME, "beam_twist", 0.6f, 8);
        SkillModel.scatter(look, here.clone().add(0, 1, 0), null, THEME, "shard", 7, 1.4, 1, 0.45f, 9);
        caster.teleport(place, PlayerTeleportEvent.TeleportCause.PLUGIN);
        caster.setVelocity(new Vector(0, 0.25, 0));
        caster.setFallDistance(0);
        SafeLanding.grant(caster);
        SkillSound.play(place, "shadow/swap", 1f, 1.15f);
        if (stuckIn == null) {
            own.prop.end();
            return;
        }
        caster.swingMainHand();
        slashAt = currentTicks + SLASH_TICKS;
    }

    /** Before the enemy and a little above them, where the caster still looks at them. Or right at the wall. */
    private Location blinkPlace() {
        Vector back = flight.clone().setY(0);
        if (back.lengthSquared() < 0.01) back = forward();
        back.normalize().multiply(-1);
        Location look = caster.getLocation();
        List<Location> places = new ArrayList<>();
        if (stuckIn != null) {
            double out = stuckIn.getWidth() / 2 + 1.1;
            for (double up : new double[]{1.1, 0.5, 0}) places.add(stuckIn.getLocation().add(back.clone().multiply(out)).add(0, up, 0));
            places.add(stuckIn.getLocation().add(0, stuckIn.getHeight() + 0.1, 0));
        } else {
            for (double out : new double[]{0.5, 0.9, 1.4}) {
                places.add(stuck.clone().add(flight.clone().multiply(-out)).add(0, -0.9, 0));
                places.add(stuck.clone().add(flight.clone().multiply(-out)).add(0, 0.1, 0));
            }
        }
        for (Location place : places) {
            place.setYaw(look.getYaw());
            place.setPitch(look.getPitch());
            if (fits(place)) return place;
        }
        return null;
    }

    private void slash() {
        if (!isThere(stuckIn)) return;
        Vector way = middle(stuckIn).subtract(caster.getEyeLocation()).toVector();
        SkillModel.cut(look, middle(stuckIn), way, THEME, "slash", 2.6f, 0.6f, 6);
        if (!hit(stuckIn, blinkMultiplier, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL)) return;
        impact(stuckIn, way, Impact.MEDIUM);
        SkillSound.play(stuckIn, "shadow/hit", 1f, 0.9f);
    }

    private void tickMark() {
        if (target == null) return;
        if (!ShadowMark.isCurrent(target, token) || !isThere(target) || currentTicks >= markedUntil) {
            boolean used = isThere(target) && currentTicks < markedUntil && !target.getTags().contains(ShadowMark.tag(caster));
            ShadowMark.clearIfCurrent(caster, target, token);
            if (used) plunge(target);
            target = null;
            if (mark != null && used) mark.remove();
            else if (mark != null) mark.end();
            mark = null;
            return;
        }
        mark.move(markPlace(target));
    }

    /** A mark that is used up falls into the enemy. */
    private void plunge(LivingEntity marked) {
        SkillProp blade = LooseProp.show(look, "shadow_dagger", markPlace(marked), MARK_SIZE, PLUNGE_TICKS, null);
        wieldPlain(blade, caster);
        blade.turn(new Vector(0, -1, 0));
        blade.pose("plunge");
    }

    /** Clear of the head, the name and the health bar. */
    private static Location markPlace(LivingEntity marked) {
        Location place = marked.getLocation().add(0, marked.getHeight() + 1.35, 0);
        place.setRotation(0, 0);
        return place;
    }

    private void strike(LivingEntity entity, Vector direction, Location at, double factor) {
        if (!hit(entity, factor, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL)) return;
        BossControl.apply(caster, entity, 10);
        impact(entity, direction, Impact.LIGHT);
        SkillModel.ring(look, at, direction, THEME, 0.2f, 1.4f, 7);
        SkillModel.scatter(look, at, direction, THEME, "shard", 6, 1.6, 0.6, 0.45f, 8);
        SkillSound.play(at, "shadow/hit", 0.9f, 1f);
        if (target == entity || entity.isDead()) return;
        if (target != null) ShadowMark.clearIfCurrent(caster, target, token);
        target = entity;
        token = ShadowMark.apply(caster, entity);
        markedUntil = currentTicks + markTicks;
        keepAliveTicks = Math.max(keepAliveTicks, markedUntil + 1);
        if (mark == null) {
            mark = model("shadow_dagger", markPlace(entity), MARK_SIZE);
            wieldPlain(mark, caster);
            mark.turn(new Vector(0, -1, 0));
            mark.pose("hang");
        }
        triggerTraits(entity);
    }

    private class Dagger {

        private final Location position;
        private final Vector direction;
        private final double factor;
        private final SkillProp prop;
        private double gone;

        Dagger(Location from, Vector direction, double factor) {
            this.position = from;
            this.direction = direction;
            this.factor = factor;
            prop = model("shadow_dagger", from, 1);
            wieldPlain(prop, caster);
            prop.turn(direction);
            prop.pose("fly");
        }

        /** @return whether it arrived */
        boolean fly() {
            RayTraceResult hit = position.getWorld().rayTrace(position, direction, speed, FluidCollisionMode.NEVER, true, HIT_SIZE,
                    entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living));
            Vector next = hit == null ? position.toVector().add(direction.clone().multiply(speed)) : hit.getHitPosition();
            SkillModel.flash(look, position, next, THEME, "beam", 0.16f, 6);
            position.set(next.getX(), next.getY(), next.getZ());
            gone += speed;
            prop.move(position);
            if (hit == null && gone < range) return false;
            if (hit == null) {
                prop.end();
                return true;
            }
            LivingEntity struck = hit.getHitEntity() instanceof LivingEntity entity ? entity : null;
            if (this == own) {
                stuck = position.clone();
                stuckIn = struck;
                flight = direction;
                blinkUntil = currentTicks + blinkWindow;
            }
            if (struck != null) {
                prop.remove();
                strike(struck, direction, position, factor);
                return true;
            }
            if (this == own) prop.pose("stick");
            else prop.end();
            SkillModel.scatter(look, position, direction.clone().multiply(-1), THEME, "shard", 5, 1.1, 0.8, 0.35f, 7);
            SkillSound.play(position, "shadow/hit", 0.5f, 1.4f);
            return true;
        }
    }

    @Override
    protected void cleanup() {
        if (target != null) ShadowMark.clearIfCurrent(caster, target, token);
        target = null;
        super.cleanup();
    }
}
