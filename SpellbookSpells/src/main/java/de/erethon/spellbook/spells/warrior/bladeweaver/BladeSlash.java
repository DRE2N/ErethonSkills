package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.spells.vfx.DashLine;
import org.joml.Vector3f;
import org.joml.Quaternionf;
import org.bukkit.entity.ItemDisplay;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import org.bukkit.Bukkit;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A step into a burning cut that flies through every enemy. Each one hit brings back a charge of Blade Step sooner.
 * Whoever is in the air is carried along.
 * In demon form three of them fan out. An enemy is only hit by one of them.
 */
public class BladeSlash extends BladeweaverBaseSpell {

    /** The size of the cut for each block of width of the hitbox. */
    private static final double CUT_SIZE = 2.1;
    /** It leans to the side, so that the caster sees more of it than its back. */
    private static final float CUT_TILT = 0.6f;
    private static final double EMBER_LENGTH = 3.5;

    private final double projectileSpeed = Math.max(0.2, data.getDouble("projectileSpeed", 1.5));
    private final double maxDistance = data.getDouble("maxDistance", 20.0);
    private final double hitboxWidth = data.getDouble("hitboxWidth", 1.6);
    private final double stepRecharge = data.getDouble("stepRecharge", 1);
    private final double demonFanDegrees = data.getDouble("demonFanDegrees", 16);
    private final List<Cut> cuts = new ArrayList<>();
    private final Set<UUID> struck = new HashSet<>();

    private final double stepSpeed = data.getDouble("stepSpeed", 0.45);
    private final double carrySpeed = data.getDouble("carrySpeed", 0.75);

    private final double openMultiplier = data.getDouble("openMultiplier", 1.45);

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
        stride(direction, stepSpeed);
        // Whoever stands right in front is hit with the press.
        cuts.forEach(Cut::strike);
        SkillModel.ring(look, from.clone().add(direction), direction, theme(), 0.4f, 2.2f, 7);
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

    @Override
    protected void cleanup() {
        cuts.forEach(Cut::fade);
        cuts.clear();
        super.cleanup();
    }

    private class Cut {

        private final Vector direction;
        private final Location position;
        private final ItemDisplay cut;
        private final DashLine embers;

        Cut(Location from, Vector direction) {
            this.direction = direction;
            position = from.clone().add(direction.clone().multiply(0.8));
            cut = SkillModel.spawn(look, position, theme(), "crescent", new Vector3f(1.4f), rotation());
            embers = new DashLine(look, position.getWorld(), position.toVector(), direction, theme(), 0.7f);
        }

        private Quaternionf rotation() {
            return SkillVfx.projectileRotation(direction).rotateX(CUT_TILT);
        }

        /** @return whether the cut ended at a wall */
        boolean fly() {
            RayTraceResult wall = position.getWorld().rayTraceBlocks(position, direction, projectileSpeed, FluidCollisionMode.NEVER, true);
            strike();
            if (wall != null) {
                Location at = wall.getHitPosition().toLocation(position.getWorld());
                SkillModel.ring(look, at, direction, theme(), 0.4f, 2.6f, 7);
                SkillModel.scatter(look, at, direction.clone().multiply(-1), theme(), "shard", 7, 1.8, 0.8, 0.5f, 8);
                SkillSound.play(at, "bladeweaver/hit", 0.8f, 1.2f);
                cut.remove();
                embers.fade(3);
                return true;
            }
            position.add(direction.clone().multiply(projectileSpeed));
            SkillVfx.move(cut, position);
            float size = (float) (hitboxWidth * CUT_SIZE * Math.min(1, 0.5 + gone / 8));
            SkillModel.pose(cut, new Vector3f(), new Vector3f(size, size * 1.3f, size), rotation(), 1);
            embers.draw(position.toVector().subtract(direction.clone().multiply(Math.min(EMBER_LENGTH, gone + 0.5))), position.toVector());
            if (currentTicks % 2 == 0) {
                SkillModel.scatter(look, position, direction.clone().multiply(-1), theme(), "shard", 2, 1.2, 0.5, 0.4f, 7);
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
                        || !struck.add(target.getUniqueId()) || !hit(target, opening(target, openMultiplier), null)) continue;
                BossControl.apply(caster, target, 15);
                showHit(target, direction, 1.1f);
                if (openings().isAirborne(target)) carry(target);
                SpellData step = Bukkit.getServer().getSpellbookAPI().getLibrary().getSpellByID("BladeStep");
                if (step != null) BladeStep.recharge(caster, step, (long) (stepRecharge * 1000));
                SkillSound.playTo(caster, "bladeweaver/ready", 0.45f, Math.min(1.8f, 0.9f + 0.15f * struck.size()));
            }
        }

        /** The cut takes somebody in the air along, into others or against a wall. */
        private void carry(LivingEntity target) {
            double speed = carrySpeed * (target instanceof Player ? 0.6 : 1);
            Spellbook.push(caster, target, direction.clone().setY(0).multiply(speed).setY(0.32));
        }

        void fade() {
            SkillModel.pose(cut, direction.clone().multiply(1.2).toVector3f(), new Vector3f(3.6f, 0.01f, 3.6f), rotation(), 3);
            SkillVfx.removeAfter(cut, 4);
            embers.fade(3);
        }
    }
}
