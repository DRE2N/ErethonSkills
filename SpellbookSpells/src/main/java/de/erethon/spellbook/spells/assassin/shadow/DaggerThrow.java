package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** A thrown dagger that marks the enemy it hits. The echo throws one as well, to where the caster aims. */
public class DaggerThrow extends ShadowBaseSpell {

    private static final double HIT_SIZE = 0.35;

    private final double speed = Math.max(0.3, data.getDouble("speed", 2.4));
    private final double echoDamageMultiplier = data.getDouble("echoDamageMultiplier", 0.6);
    private final int markTicks = duration * 20;
    private final List<Dagger> daggers = new ArrayList<>();
    private String token;
    private ItemDisplay stuck;
    private int markedUntil;

    public DaggerThrow(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = (int) Math.ceil(range / speed) + 3;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location eye = caster.getEyeLocation();
        LivingEntity help = aimed(range, 3);
        Vector direction = help != null && !(caster instanceof org.bukkit.entity.Player)
                ? help.getBoundingBox().getCenter().subtract(eye.toVector()).normalize() : eye.getDirection();
        daggers.add(new Dagger(eye.clone().add(direction.clone().multiply(0.6)).add(0, -0.15, 0), direction, 1));
        caster.swingMainHand();
        SkillSound.play(caster, "shadow/throw", 0.9f, 1f);
        LivingEcho echo = LivingEcho.of(caster);
        if (echo != null) {
            Vector point = aimPoint(eye, direction);
            echo.face(point);
            echo.swing(null);
            Location from = echo.eye().add(0, -0.15, 0);
            Vector way = point.subtract(from.toVector());
            if (way.lengthSquared() > 0.5) {
                daggers.add(new Dagger(from, way.normalize(), echoDamageMultiplier));
                SkillSound.play(from, "shadow/throw", 0.7f, 0.85f);
            }
        }
        return true;
    }

    private Vector aimPoint(Location eye, Vector direction) {
        RayTraceResult hit = eye.getWorld().rayTrace(eye, direction, range, FluidCollisionMode.NEVER, true, HIT_SIZE,
                entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living));
        return hit == null ? eye.toVector().add(direction.clone().multiply(range)) : hit.getHitPosition();
    }

    @Override
    protected void onTick() {
        super.onTick();
        daggers.removeIf(Dagger::fly);
        if (target == null) return;
        if (!ShadowMark.isCurrent(target, token) || !target.isValid() || target.isDead() || currentTicks >= markedUntil) {
            ShadowMark.clearIfCurrent(caster, target, token);
            target = null;
            if (stuck != null) stuck.remove();
            endSpell();
            return;
        }
        SkillVfx.move(stuck, markPlace(target));
        if (currentTicks % 10 == 0) {
            float beat = currentTicks / 10 % 2 == 0 ? 0.8f : 1f;
            SkillModel.pose(stuck, new Vector3f(), new Vector3f(beat), markRotation(currentTicks * 0.16f), 10);
        }
    }

    /** Clear of the head, the name and the health bar. */
    private static Location markPlace(LivingEntity marked) {
        return marked.getLocation().add(0, marked.getHeight() + 1.35, 0);
    }

    /** The dagger hangs above the marked enemy with its tip down. */
    private static Quaternionf markRotation(float turn) {
        return new Quaternionf().rotateY(turn).rotateZ((float) -Math.PI / 2);
    }

    private void strike(LivingEntity entity, Vector direction, Location at, double factor) {
        if (!hit(entity, factor, Attribute.ADVANTAGE_PHYSICAL, PDamageType.PHYSICAL)) return;
        BossControl.apply(caster, entity, 10);
        SkillModel.ring(look, at, direction, THEME, 0.2f, 1.4f, 7);
        SkillModel.scatter(look, at, direction, THEME, "shard", 6, 1.6, 0.6, 0.45f, 8);
        SkillSound.play(at, "shadow/hit", 0.9f, 1f);
        if (target == entity) return;
        if (target != null) ShadowMark.clearIfCurrent(caster, target, token);
        target = entity;
        token = ShadowMark.apply(caster, entity);
        markedUntil = currentTicks + markTicks;
        keepAliveTicks = Math.max(keepAliveTicks, markedUntil + 1);
        if (stuck == null) {
            stuck = trackVfx(SkillModel.spawn(look, markPlace(entity), THEME, "dagger", new Vector3f(0.1f), markRotation(0)));
        }
        triggerTraits(entity);
    }

    private class Dagger {

        private final Location position;
        private final Vector direction;
        private final double factor;
        private final ItemDisplay display;
        private double gone;

        Dagger(Location from, Vector direction, double factor) {
            this.position = from;
            this.direction = direction;
            this.factor = factor;
            display = trackVfx(SkillModel.spawn(look, from, THEME, "dagger", new Vector3f(0.95f), SkillVfx.projectileRotation(direction)));
        }

        boolean fly() {
            RayTraceResult hit = position.getWorld().rayTrace(position, direction, speed, FluidCollisionMode.NEVER, true, HIT_SIZE,
                    entity -> entity instanceof LivingEntity living && Spellbook.canAttack(caster, living));
            Vector next = hit == null ? position.toVector().add(direction.clone().multiply(speed)) : hit.getHitPosition();
            SkillModel.flash(look, position, next, THEME, "beam", 0.16f, 6);
            position.set(next.getX(), next.getY(), next.getZ());
            gone += speed;
            if (hit == null && gone < range) {
                SkillVfx.move(display, position);
                SkillModel.pose(display, new Vector3f(), new Vector3f(0.95f),
                        SkillVfx.projectileRotation(direction).rotateX((float) gone * 0.7f), 1);
                return false;
            }
            display.remove();
            if (hit != null && hit.getHitEntity() instanceof LivingEntity entity) {
                strike(entity, direction, position, factor);
            } else if (hit != null) {
                SkillModel.scatter(look, position, direction.clone().multiply(-1), THEME, "shard", 5, 1.1, 0.8, 0.35f, 7);
                SkillSound.play(position, "shadow/hit", 0.5f, 1.4f);
            }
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
