package de.erethon.spellbook.spells.assassin.sharpshooter;

import de.erethon.spellbook.api.SpellbookSpell;

import java.util.List;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import de.erethon.spellbook.utils.SafeLanding;
import de.erethon.spellbook.utils.Facing;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

/**
 * A wave of pressure that goes off at once where the caster looks. It throws enemies away in a line, and the caster the other
 * way: a bit on the ground, far if they aim at the ground or are in the air. Sneaking holds them in place. Enemies who hit a
 * wall are hurt again, slowed and off balance. A Gravity Snare in front is thrown as a whole. A hit gives the caster Regeneration.
 */
@Controls({Control.KNOCKBACK, Control.SLOW})
public class ConcussiveBlast extends SharpshooterBaseSpell {

    private static final int LATEST_SLAM = 10;
    /** The wave starts a bit ahead, so that it does not cover the view of the caster. */
    private static final double START = 1.5;
    private static final int RINGS = 3;
    private static final double MOST_SIDEWAYS = 0.35;

    private final double coneRange = data.getDouble("coneRange", 5.5);
    private final double coneAngle = data.getDouble("coneAngle", 75);
    private final double knockback = data.getDouble("knockback", 1.1);
    private final double selfLaunch = data.getDouble("selfLaunch", 1.15);
    private final double kickback = data.getDouble("kickback", 0.55);
    private final double groundReach = data.getDouble("groundReach", 3.5);
    private final double wallDistance = data.getDouble("wallDistance", 4);
    private final double wallDamageMultiplier = data.getDouble("wallDamageMultiplier", 0.75);
    private final double slamReach = data.getDouble("slamReach", 1.5);
    private final int wallSlowTicks = data.getInt("wallSlowTicks", 30);
    private final int regenerationTicks = data.getInt("regenerationTicks", 80);
    private final EffectData slow = Spellbook.getEffectData("Slow");
    private final EffectData regeneration = Spellbook.getEffectData("Regeneration");

    public ConcussiveBlast(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = LATEST_SLAM + 4;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location eye = caster.getEyeLocation();
        Vector direction = eye.getDirection();
        show(SharpshooterBasicAttack.seekerTip(caster), direction);
        boolean struck = false;
        for (LivingEntity target : eye.getNearbyLivingEntities(coneRange + 1)) {
            if (Spellbook.canAttack(caster, target) && isInBlast(target, eye, direction)) struck |= hit(target, direction);
        }
        if (struck && regeneration != null) caster.addEffect(caster, regeneration, regenerationTicks, 1);
        for (SpellbookSpell spell : List.copyOf(caster.getActiveSpells())) {
            if (spell instanceof GravitySnare snare) snare.blast(eye, direction, coneRange, coneAngle / 2);
        }
        launchSelf(eye, direction);
        return true;
    }

    private boolean isInBlast(LivingEntity target, Location eye, Vector direction) {
        BoundingBox body = target.getBoundingBox();
        double distance = Facing.distance(eye.toVector(), body);
        if (distance > coneRange || !caster.hasLineOfSight(target)) return false;
        return distance < 1.4 || Math.toDegrees(Facing.lookingPast(eye.toVector(), direction, body, target.getWidth())) <= coneAngle / 2;
    }

    /** @return whether the target lost health */
    private boolean hit(LivingEntity target, Vector direction) {
        if (!damage(target, 1)) return false;
        if (BossControl.apply(caster, target, 45)) return true;
        // Along the blast, and only a little to the side, so that the caster decides where they fly.
        Vector side = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        Vector ahead = direction.clone().setY(0);
        Vector push = (ahead.lengthSquared() > 0.05 ? ahead : side.lengthSquared() > 0.01 ? side.clone() : forward()).normalize();
        if (side.lengthSquared() > 0.01) push.add(side.normalize().multiply(MOST_SIDEWAYS)).normalize();
        boolean thrown = Spellbook.push(caster, target, push.clone().multiply(knockback).setY(0.34));
        impact(target, push, Impact.HEAVY);
        if (!thrown) return true;
        Location middle = target.getLocation().add(0, target.getHeight() / 2, 0);
        RayTraceResult wall = middle.getWorld().rayTraceBlocks(middle, push, wallDistance, FluidCollisionMode.NEVER, true);
        if (wall == null || wall.getHitBlockFace() == null) return true;
        Location impact = wall.getHitPosition().toLocation(middle.getWorld());
        Vector face = wall.getHitBlockFace().getDirection();
        awaitSlam(target, impact, face, push, LATEST_SLAM);
        return true;
    }

    /** How long the flight takes depends on the connection of a player. Whoever never gets to the wall is not hurt by it. */
    private void awaitSlam(LivingEntity target, Location wall, Vector face, Vector way, int ticksLeft) {
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> {
            if (!caster.isValid() || !target.isValid() || target.isDead() || target.getWorld() != wall.getWorld()) return;
            if (middle(target).distance(wall) - target.getWidth() / 2 <= slamReach) slam(target, wall, face, way);
            else if (ticksLeft > 1) awaitSlam(target, wall, face, way, ticksLeft - 1);
        }, 1);
    }

    private void slam(LivingEntity target, Location wall, Vector face, Vector way) {
        if (!damage(target, wallDamageMultiplier)) return;
        impact(target, way, Impact.MEDIUM);
        openings().throwOff(caster, target);
        target.addEffect(caster, slow, wallSlowTicks, 2);
        SkillSound.play(wall, "sharpshooter/slam", 1.4f, 1f);
        SkillModel.ring(look, wall, face, SharpshooterBasicAttack.THEME, 0.4f, 3.4f, 10);
        SkillModel.scatter(look, wall, face, SharpshooterBasicAttack.THEME, "shard", 12, 2.4, 0.9, 0.6f, 11);
    }

    private boolean damage(LivingEntity target, double factor) {
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_PHYSICAL) * factor;
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.PHYSICAL));
        return target.getHealth() + target.getAbsorptionAmount() < before;
    }

    private void launchSelf(Location eye, Vector direction) {
        boolean atGround = direction.getY() < -0.5 && eye.getWorld().rayTraceBlocks(eye, direction, groundReach,
                FluidCollisionMode.NEVER, true) != null;
        boolean standing = caster.isOnGround() && !atGround;
        if (standing && caster.isSneaking()) return;
        Vector launch = direction.clone().multiply(-(standing ? kickback : selfLaunch));
        launch.setY(standing ? 0.22 : Math.max(launch.getY(), 0.42));
        caster.setVelocity(launch);
        SafeLanding.grant(caster);
        if (standing) return;
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, 0.6f, 4.2f, 10);
    }

    private void show(Location tip, Vector direction) {
        SkillSound.play(tip, "sharpshooter/blast", 1.6f, 1f);
        float width = (float) (2 * coneRange * Math.tan(Math.toRadians(coneAngle / 2)));
        Location start = tip.clone().add(direction.clone().multiply(START));
        float length = (float) (coneRange - START);
        ItemDisplay cone = trackVfx(SkillModel.spawn(look, start, SharpshooterBasicAttack.THEME, "gust",
                new Vector3f(0.4f), SkillVfx.projectileRotation(direction)));
        trackVfxTask(Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> SkillModel.pose(cone,
                direction.clone().multiply(length / 2).toVector3f(), new Vector3f(length, width, width),
                SkillVfx.projectileRotation(direction).rotateX(1.2f), 4), 1));
        // One after the other, each as wide as the wave is there. They are thin, so that the enemy stays in sight.
        for (int i = 0; i < RINGS; i++) {
            double share = (START + length * (i + 1) / RINGS) / coneRange;
            Location place = tip.clone().add(direction.clone().multiply(coneRange * share));
            Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> SkillModel.fly(look, place, direction,
                    SharpshooterBasicAttack.THEME, "wave", width * (float) share * 0.55f, width * (float) share, 4), i);
        }
        SkillModel.scatter(look, tip, direction, SharpshooterBasicAttack.THEME, "shard", 6, coneRange, 0.45, 0.6f, 6);
    }
}
