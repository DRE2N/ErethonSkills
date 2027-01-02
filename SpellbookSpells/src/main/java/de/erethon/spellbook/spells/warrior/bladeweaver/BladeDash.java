package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.spells.vfx.DashLine;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.Combo;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.Recastable;
import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.HeldBlade;
import de.erethon.spellbook.utils.SafeLanding;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Draws the blade back for a moment and charges. The first enemy in the way is cut up into the air and the caster follows. Pressed again up there,
 * both come down blade first and everybody below is hit. A dash at somebody who already flies goes up to them.
 * In demon form the charge goes through everyone.
 */
@Controls(Control.LAUNCH)
public class BladeDash extends BladeweaverBaseSpell implements MovementSkill, Recastable {

    private enum Phase { DRAW, DASH, AIR, SLAM, OVER }

    private static final int EARLIEST_SLAM = 4;
    /** A second press before this belongs to the first one. */
    private static final int DOUBLE_PRESS_TICKS = 2;
    private static final int LONGEST_AIR = 60;
    private static final int LONGEST_FALL = 30;
    private static final double BLADE_SIZE = 1.15;
    private static final int STUCK_TICKS = 9;
    private static final int COOL_TICKS = 26;
    /** The line runs low, so that the caster does not look through it. */
    private static final double LINE_HEIGHT = 0.6;

    private final double dashDistance = data.getDouble("dashDistance", 8.0);
    private final double dashSpeed = Math.max(0.2, data.getDouble("dashSpeed", 1.4));
    private final double launchHeight = data.getDouble("launchHeight", 0.8);
    private final double hitboxWidth = data.getDouble("hitboxWidth", 1.5);
    private final double slamRadius = data.getDouble("slamRadius", 3);
    private final double slamShare = data.getDouble("slamShare", 0.7);
    private final double openMultiplier = data.getDouble("openMultiplier", 1.45);
    private final int longestDash = (int) Math.ceil(dashDistance / dashSpeed) + 2;
    private final Set<UUID> struck = new HashSet<>();
    private final Set<LivingEntity> thrown = new LinkedHashSet<>();

    private int drawTicks = Math.max(0, data.getInt("drawTicks", 3));
    private Phase phase = Phase.DRAW;
    private int since;
    private Vector direction;
    private double rise;
    /** The blow down was asked for before it was possible. */
    private boolean slamPressed;
    private Location start;
    private Vector last;
    private HeldBlade blade;
    private DashLine line;

    public BladeDash(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = drawTicks + longestDash + LONGEST_AIR + LONGEST_FALL + 4;
    }

    @Override
    public boolean isActing() {
        return phase == Phase.DRAW || phase == Phase.DASH || phase == Phase.SLAM;
    }

    @Override
    protected int castTicks() {
        return phase == Phase.DRAW ? drawTicks : 0;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        direction = facing();
        LivingEntity flying = aimed(dashDistance, 20);
        if (flying != null && openings().isAirborne(flying)) {
            Vector way = flying.getLocation().toVector().subtract(caster.getLocation().toVector());
            double level = Math.hypot(way.getX(), way.getZ());
            if (level > 0.5) direction = way.clone().setY(0).normalize();
            rise = Math.clamp(way.getY() / Math.max(1, level / dashSpeed), 0, 0.9);
            // They would be out of the air by then.
            drawTicks = 0;
        }
        if (drawTicks > 0) draw();
        else charge();
        return true;
    }

    /** The blade goes back to the hip and the way lights up. */
    private void draw() {
        telegraphLane(caster.getLocation(), direction, dashDistance, hitboxWidth).charge(drawTicks).show();
        blade = trackVfx(new HeldBlade(look, hip(), HeldWeapon.of(caster), theme(), "greatsword", BLADE_SIZE, direction, 0));
        HeldBlade drawn = blade;
        after(1, () -> drawn.pose(direction.clone().multiply(-0.5), BLADE_SIZE, direction, 0, Math.max(1, drawTicks - 1)));
        SkillModel.ring(look, caster.getLocation().add(0, 1, 0), direction, theme(), 2.2f, 0.5f, drawTicks + 2);
        SkillSound.play(caster, "bladeweaver/gate_blade", 0.8f, 0.8f);
    }

    /** Beside the view of the caster. */
    private Location hip() {
        Location at = ahead(0.3, caster.getHeight() * 0.5).add(-direction.getZ() * 0.55, 0, direction.getX() * 0.55);
        at.setRotation(0, 0);
        return at;
    }

    private void charge() {
        if (blade != null) blade.remove();
        enter(Phase.DASH);
        start = caster.getLocation();
        last = start.toVector();
        caster.setVelocity(direction.clone().multiply(dashSpeed).setY(Math.max(0.08, rise)));
        caster.swingMainHand();
        line = new DashLine(look, caster.getWorld(), ahead(-0.2, LINE_HEIGHT).toVector(), direction, theme(), 1.4f);
        SkillModel.ring(look, caster.getLocation().add(0, 1, 0), direction, theme(), 0.5f, 3f, 9);
        SkillSound.play(caster, "bladeweaver/dash", 1f, 1f);
    }

    private Location front() {
        return ahead(1.3, 0.85);
    }

    private Location ahead(double distance, double height) {
        Location at = caster.getLocation().add(direction.clone().multiply(distance)).add(0, height, 0);
        at.setRotation(0, 0);
        return at;
    }

    @Override
    protected void onTick() {
        super.onTick();
        since++;
        switch (phase) {
            case DRAW -> {
                blade.move(hip());
                if (since >= drawTicks) charge();
            }
            case DASH -> dash();
            // Nothing is left to strike down as soon as everybody stands again.
            case AIR -> {
                if (slamPressed && since >= EARLIEST_SLAM && inAir()) pressSlam();
                else if (since > EARLIEST_SLAM && !inAir() || since > LONGEST_AIR) finish();
            }
            case SLAM -> fall();
            case OVER -> {
            }
        }
    }

    private void dash() {
        Vector position = caster.getLocation().toVector();
        double gone = position.clone().subtract(start.toVector()).setY(0).length();
        boolean blocked = since > 3 && position.distanceSquared(last) < 0.01;
        line.draw(ahead(0.5, LINE_HEIGHT).toVector());
        strikeAlong(position);
        last = position;
        if (phase != Phase.DASH) return;
        if (gone >= dashDistance || blocked || since >= longestDash) {
            stop(direction.clone().multiply(0.35));
            if (thrown.isEmpty()) finish();
            else enter(Phase.AIR);
            return;
        }
        // The caster gets no slower on the way, but still falls.
        double up = Math.max(climb(direction), rise > 0 ? rise : Math.min(0.1, caster.getVelocity().getY()));
        caster.setVelocity(direction.clone().multiply(Math.min(dashSpeed, dashDistance - gone + 0.3)).setY(up));
    }

    private void enter(Phase next) {
        phase = next;
        since = 0;
    }

    private void finish() {
        enter(Phase.OVER);
        endSpell();
    }

    /** The whole way since the last tick counts, or fast dashes would jump over enemies. */
    private void strikeAlong(Vector position) {
        BoundingBox lane = BoundingBox.of(last, position.clone().add(direction)).expand(hitboxWidth / 2, 0, hitboxWidth / 2)
                .expand(0, 0.4, 0, 0, 2, 0);
        for (LivingEntity target : caster.getWorld().getNearbyLivingEntities(caster.getLocation(), dashSpeed + 3)) {
            if (!Spellbook.canAttack(caster, target) || !target.getBoundingBox().overlaps(lane)
                    || !struck.add(target.getUniqueId()) || !hit(target, opening(target, openMultiplier), null)) continue;
            showHit(target, new Vector(0, 1, 0), 1.5f);
            uppercut(target);
            launch(target, direction.clone().multiply(0.18), launchHeight, 45);
            thrown.add(target);
            SkillSound.play(target, "bladeweaver/launch", 1f, 1f);
            if (isInDemonForm()) continue;
            // The caster rises as well, so that the next blow reaches the target in the air.
            stop(direction.clone().multiply(0.12).setY(0.52));
            SafeLanding.grant(caster);
            enter(Phase.AIR);
            return;
        }
    }

    /** An upright cut that rises with the target. */
    private void uppercut(LivingEntity target) {
        Vector up = direction.clone().multiply(0.25).setY(1);
        SkillModel.cut(look, target.getLocation().add(0, 0.6, 0), up, theme(), "slash", 3.4f, (float) Math.PI / 2, 6);
        SkillModel.flash(look, target.getLocation(), target.getLocation().add(up.multiply(3)).toVector(), theme(), "beam_glow", 1f, 6);
    }

    private void stop(Vector velocity) {
        caster.setVelocity(velocity.setY(velocity.getY() == 0 ? caster.getVelocity().getY() : velocity.getY()));
        caster.swingMainHand();
        line.fade(5);
        SkillModel.ring(look, front(), direction, theme(), 0.6f, 2.8f, 7);
    }

    /* The blow down */

    private boolean inAir() {
        return !caster.isOnGround() || thrown.stream().anyMatch(openings()::isAirborne);
    }

    @Override
    public boolean recast() {
        if (phase == Phase.DRAW || phase == Phase.SLAM) return true;
        if (phase == Phase.DASH) {
            slamPressed |= since > DOUBLE_PRESS_TICKS;
            return true;
        }
        if (phase != Phase.AIR || !inAir()) return false;
        if (since < EARLIEST_SLAM) slamPressed = true;
        else pressSlam();
        return true;
    }

    private void pressSlam() {
        slamPressed = false;
        Combo.note(caster, getClass());
        slam();
    }

    @Override
    public Recast recastState() {
        return switch (phase) {
            case AIR -> since >= EARLIEST_SLAM && inAir() ? Recast.READY : Recast.SOON;
            case OVER -> Recast.OVER;
            default -> Recast.SOON;
        };
    }

    private void slam() {
        enter(Phase.SLAM);
        caster.swingMainHand();
        caster.setVelocity(new Vector(0, -1.3, 0));
        SafeLanding.grant(caster);
        SkillSound.play(caster, "bladeweaver/finisher", 1f, 0.9f);
        blade = trackVfx(new HeldBlade(look, ahead(0.9, 1.6), HeldWeapon.of(caster), theme(), "greatsword", BLADE_SIZE * 1.3, new Vector(0, -1, 0), 0));
        line = new DashLine(look, caster.getWorld(), ahead(0.9, 2).toVector(), new Vector(0, -1, 0), theme(), 1.2f);
        thrown.removeIf(target -> !openings().isAirborne(target) || target.getWorld() != caster.getWorld()
                || target.getLocation().distanceSquared(caster.getLocation()) > 49);
        for (LivingEntity target : thrown) {
            if (!hit(target, slamShare * finisher(target), null)) continue;
            // The ground gives the impact.
            SkillModel.flash(look, middle(target).add(0, 1.5, 0), target.getLocation().toVector(), theme(), "beam_glow", 1.4f, 6);
            SkillModel.scatter(look, middle(target), new Vector(0, -1, 0), theme(), "shard", 6, 2, 0.5, 0.5f, 7);
            SkillSound.play(target, "bladeweaver/hit", 1f, 0.85f);
            openings().slam(caster, target, Impact.HEAVY);
        }
    }

    private void fall() {
        blade.move(ahead(0.9, 1.6));
        line.draw(ahead(0.9, 0.4).toVector());
        boolean landed = since > 1 && caster.isOnGround() || caster.isInWater();
        if (!landed && since < LONGEST_FALL) {
            // A hit on the way may have held the caster up.
            if (caster.getVelocity().getY() > -0.9) caster.setVelocity(caster.getVelocity().setY(-1.3));
            return;
        }
        blade.remove();
        line.fade(5);
        if (landed) land();
        finish();
    }

    private void land() {
        Location ground = floor(ahead(0.8, 0));
        SkillModel.ring(look, ground.clone().add(0, 0.2, 0), new Vector(0, 1, 0), theme(), 0.8f, (float) slamRadius * 2.2f, 8);
        SkillModel.scatter(look, ground.clone().add(0, 0.2, 0), new Vector(0, 1, 0), theme(), "shard", 8, 2, 1, 0.6f, 9);
        SkillSound.play(ground, "bladeweaver/impact", 1f, 1.1f);
        inStyle(Telegraph.cracks(ground, slamRadius, 2, COOL_TICKS)).show();
        // The blade stays in the ground for a moment.
        new HeldBlade(look, ground.clone().add(0, 1.5, 0), HeldWeapon.of(caster), theme(), "greatsword", BLADE_SIZE * 1.3,
                new Vector(0, -1, 0), 0).removeAfter(STUCK_TICKS);
        for (LivingEntity target : enemies(ground, slamRadius, 2.5)) {
            if (thrown.contains(target) || !hit(target, slamShare, null)) continue;
            showHit(target, target.getLocation().subtract(ground).toVector().setY(0.2), 1.2f, Impact.HEAVY);
        }
    }

    @Override
    protected void cleanup() {
        if (line != null) line.fade(3);
        super.cleanup();
    }
}
