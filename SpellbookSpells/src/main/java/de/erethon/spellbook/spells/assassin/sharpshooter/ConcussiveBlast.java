package de.erethon.spellbook.spells.assassin.sharpshooter;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import de.erethon.spellbook.utils.SafeLanding;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Vector3f;

/**
 * A blast that goes off at once where the caster looks. It throws enemies away, and the caster as well if they fire it
 * at the ground or in the air. Enemies thrown against a wall are hurt again and slowed.
 */
@Controls({Control.KNOCKBACK, Control.SLOW})
public class ConcussiveBlast extends SharpshooterBaseSpell {

    private static final int SLAM_DELAY = 4;

    private final double coneRange = data.getDouble("coneRange", 5.5);
    private final double coneAngle = data.getDouble("coneAngle", 75);
    private final double knockback = data.getDouble("knockback", 1.1);
    private final double selfLaunch = data.getDouble("selfLaunch", 1.15);
    private final double groundReach = data.getDouble("groundReach", 3.5);
    private final double wallDistance = data.getDouble("wallDistance", 4);
    private final double wallDamageMultiplier = data.getDouble("wallDamageMultiplier", 0.75);
    private final int wallSlowTicks = data.getInt("wallSlowTicks", 30);
    private final EffectData slow = Spellbook.getEffectData("Slow");

    public ConcussiveBlast(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = SLAM_DELAY + 4;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location eye = caster.getEyeLocation();
        Vector direction = eye.getDirection();
        show(SharpshooterBasicAttack.muzzle(caster), direction);
        for (LivingEntity target : eye.getNearbyLivingEntities(coneRange + 1)) {
            if (Spellbook.canAttack(caster, target) && isInBlast(target, eye, direction)) hit(target, direction);
        }
        launchSelf(eye, direction);
        return true;
    }

    private boolean isInBlast(LivingEntity target, Location eye, Vector direction) {
        Vector way = target.getBoundingBox().getCenter().subtract(eye.toVector());
        double distance = way.length();
        if (distance - target.getWidth() / 2 > coneRange || !caster.hasLineOfSight(target)) return false;
        return distance < 1.8 || Math.toDegrees(way.angle(direction)) <= coneAngle / 2;
    }

    private void hit(LivingEntity target, Vector direction) {
        if (!damage(target, 1)) return;
        if (BossControl.apply(caster, target, 45)) return;
        Vector push = target.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        push = push.lengthSquared() < 0.01 ? direction.clone().setY(0) : push.normalize()
                .add(direction.clone().setY(0).multiply(0.8));
        if (push.lengthSquared() < 0.01) push = new Vector(0, 0, 1);
        push.normalize();
        Spellbook.push(caster, target, push.clone().multiply(knockback).setY(0.38));
        Location middle = target.getLocation().add(0, target.getHeight() / 2, 0);
        RayTraceResult wall = middle.getWorld().rayTraceBlocks(middle, push, wallDistance, FluidCollisionMode.NEVER, true);
        if (wall == null || wall.getHitBlockFace() == null) return;
        Location impact = wall.getHitPosition().toLocation(middle.getWorld());
        Vector face = wall.getHitBlockFace().getDirection();
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> slam(target, impact, face),
                SLAM_DELAY);
    }

    private void slam(LivingEntity target, Location impact, Vector face) {
        if (!caster.isValid() || !target.isValid() || target.isDead() || target.getWorld() != impact.getWorld()
                // Whoever dodged out of the push does not hit the wall.
                || target.getLocation().distanceSquared(impact) > wallDistance * wallDistance) return;
        damage(target, wallDamageMultiplier);
        Spellbook.push(caster, target, new Vector(0, 0.1, 0));
        target.addEffect(caster, slow, wallSlowTicks, 2);
        SkillSound.play(impact, "sharpshooter/slam", 1.4f, 1f);
        SkillModel.ring(look, impact, face, SharpshooterBasicAttack.THEME, 0.4f, 3.4f, 10);
        SkillModel.scatter(look, impact, face, SharpshooterBasicAttack.THEME, "shard", 12, 2.4, 0.9, 0.6f, 11);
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
        if (!atGround && caster.isOnGround()) return;
        Vector launch = direction.clone().multiply(-selfLaunch);
        launch.setY(Math.max(launch.getY(), 0.42));
        caster.setVelocity(launch);
        SafeLanding.grant(caster);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), SharpshooterBasicAttack.THEME, 0.6f, 4.2f, 10);
    }

    private void show(Location muzzle, Vector direction) {
        SkillSound.play(muzzle, "sharpshooter/blast", 1.6f, 1f);
        float length = (float) coneRange;
        float width = (float) (2 * coneRange * Math.tan(Math.toRadians(coneAngle / 2)));
        ItemDisplay cone = trackVfx(SkillModel.spawn(look, muzzle, SharpshooterBasicAttack.THEME, "cone",
                new Vector3f(0.4f), SkillVfx.projectileRotation(direction)));
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> SkillModel.pose(cone,
                direction.clone().multiply(length / 2).toVector3f(), new Vector3f(length, width, width),
                SkillVfx.projectileRotation(direction).rotateX(1.2f), 4), 1);
        for (int i = 1; i <= 3; i++) {
            SkillModel.ring(look, muzzle.clone().add(direction.clone().multiply(coneRange * i / 3.5)), direction,
                    SharpshooterBasicAttack.THEME, 0.4f * i, width * i / 3.2f, 6 + 2 * i);
        }
        SkillModel.scatter(look, muzzle, direction, SharpshooterBasicAttack.THEME, "shard", 14, coneRange, 0.45, 0.7f, 9);
    }
}
