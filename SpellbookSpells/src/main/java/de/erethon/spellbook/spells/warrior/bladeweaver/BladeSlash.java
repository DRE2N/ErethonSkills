package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A burning cut that flies through every enemy. Each one hit brings back a charge of Blade Step sooner.
 * In demon form three of them fan out. An enemy is only hit by one of them.
 */
public class BladeSlash extends BladeweaverBaseSpell {

    private final double projectileSpeed = Math.max(0.2, data.getDouble("projectileSpeed", 1.5));
    private final double maxDistance = data.getDouble("maxDistance", 20.0);
    private final double hitboxWidth = data.getDouble("hitboxWidth", 1.6);
    private final double stepRecharge = data.getDouble("stepRecharge", 1);
    private final double demonFanDegrees = data.getDouble("demonFanDegrees", 16);
    private final List<Cut> cuts = new ArrayList<>();
    private final Set<UUID> struck = new HashSet<>();

    private double gone;

    public BladeSlash(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = (int) Math.ceil(maxDistance / projectileSpeed) + 2;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location from = caster.getEyeLocation().add(0, -0.35, 0);
        Vector direction = from.getDirection();
        cuts.add(new Cut(from, direction));
        if (isInDemonForm()) {
            cuts.add(new Cut(from, direction.clone().rotateAroundY(Math.toRadians(demonFanDegrees))));
            cuts.add(new Cut(from, direction.clone().rotateAroundY(-Math.toRadians(demonFanDegrees))));
        }
        caster.swingMainHand();
        SkillModel.ring(look, from.clone().add(direction), direction, THEME, 0.4f, 2.2f, 7);
        SkillSound.play(caster, "bladeweaver/slash", 1f, isInDemonForm() ? 0.85f : 1f);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        gone += projectileSpeed;
        cuts.removeIf(Cut::fly);
        if (gone >= maxDistance) {
            cuts.forEach(Cut::fade);
            cuts.clear();
        }
        if (cuts.isEmpty()) endSpell();
    }

    private class Cut {

        private final Vector direction;
        private final Location position;
        private final Quaternionf rotation;
        private final ItemDisplay display;

        Cut(Location from, Vector direction) {
            this.direction = direction;
            position = from.clone().add(direction.clone().multiply(0.8));
            rotation = SkillVfx.projectileRotation(direction).rotateX(0.3f);
            display = trackVfx(SkillModel.spawn(look, position, THEME, "crescent", new Vector3f(1.4f), rotation));
        }

        /** @return whether the cut ended at a wall */
        boolean fly() {
            RayTraceResult wall = position.getWorld().rayTraceBlocks(position, direction, projectileSpeed, FluidCollisionMode.NEVER, true);
            strike();
            if (wall != null) {
                Location at = wall.getHitPosition().toLocation(position.getWorld());
                SkillModel.ring(look, at, direction, THEME, 0.4f, 2.6f, 7);
                SkillModel.scatter(look, at, direction.clone().multiply(-1), THEME, "shard", 7, 1.8, 0.8, 0.5f, 8);
                SkillSound.play(at, "bladeweaver/hit", 0.8f, 1.2f);
                display.remove();
                return true;
            }
            position.add(direction.clone().multiply(projectileSpeed));
            SkillVfx.move(display, position);
            // It opens on its way.
            float size = (float) (hitboxWidth * 2.1 * Math.min(1, 0.5 + gone / 8));
            SkillModel.pose(display, new Vector3f(), new Vector3f(size, size * 1.3f, size), rotation, 1);
            if (currentTicks % 2 == 0) {
                SkillModel.scatter(look, position, direction.clone().multiply(-1), THEME, "shard", 2, 1.2, 0.5, 0.4f, 7);
            }
            return false;
        }

        private void strike() {
            Vector start = position.toVector();
            BoundingBox around = BoundingBox.of(start, start.clone().add(direction.clone().multiply(projectileSpeed))).expand(hitboxWidth + 1);
            for (var entity : position.getWorld().getNearbyEntities(around)) {
                if (!(entity instanceof LivingEntity target) || !Spellbook.canAttack(caster, target)
                        || target.getBoundingBox().expand(hitboxWidth / 2, 0.3, hitboxWidth / 2)
                        .rayTrace(start, direction, projectileSpeed) == null && !target.getBoundingBox().contains(start)
                        || !struck.add(target.getUniqueId()) || !hit(target, 1, null)) continue;
                BossControl.apply(caster, target, 15);
                showHit(target, direction, 1.1f);
                SpellData step = Bukkit.getServer().getSpellbookAPI().getLibrary().getSpellByID("BladeStep");
                if (step != null) BladeStep.recharge(caster, step, (long) (stepRecharge * 1000));
            }
        }

        void fade() {
            SkillModel.pose(display, direction.clone().multiply(1.2).toVector3f(), new Vector3f(3.6f, 0.01f, 3.6f), rotation, 3);
            var plugin = Spellbook.getInstance().getImplementer();
            plugin.getServer().getScheduler().runTaskLater(plugin, display::remove, 3);
        }
    }
}
