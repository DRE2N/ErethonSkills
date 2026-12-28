package de.erethon.spellbook.spells.warrior.bladeweaver;

import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.combat.Controls;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.spells.MovementSkill;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Location;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * Charges blade first. The first enemy in the way is cut up into the air and the caster follows.
 * In demon form the charge goes through everyone.
 */
@Controls(Control.LAUNCH)
public class BladeDash extends BladeweaverBaseSpell implements MovementSkill {

    private final double dashDistance = data.getDouble("dashDistance", 8.0);
    private final double dashSpeed = Math.max(0.2, data.getDouble("dashSpeed", 1.4));
    private final double launchHeight = data.getDouble("launchHeight", 0.8);
    private final double hitboxWidth = data.getDouble("hitboxWidth", 1.5);
    private final int longestDash = (int) Math.ceil(dashDistance / dashSpeed) + 2;
    private final Set<UUID> struck = new HashSet<>();

    private Vector direction;
    private Location start;
    private Vector last;
    private boolean dashing;
    private ItemDisplay blade;
    private ItemDisplay wave;

    public BladeDash(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = longestDash + 1;
    }

    @Override
    public boolean isActing() {
        return dashing;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        start = caster.getLocation();
        last = start.toVector();
        direction = start.getDirection().setY(0);
        if (direction.lengthSquared() < 1.0E-4) direction = new Vector(0, 0, 1);
        direction.normalize();
        dashing = true;
        caster.setVelocity(direction.clone().multiply(dashSpeed).setY(0.08));
        blade = trackVfx(SkillModel.spawn(look, front(), THEME, "greatsword", new Vector3f(2.6f), SkillVfx.projectileRotation(direction)));
        wave = trackVfx(SkillModel.spawn(look, front(), THEME, "cone", new Vector3f(1.6f, 2.2f, 2.2f),
                SkillVfx.projectileRotation(direction.clone().multiply(-1))));
        SkillModel.ring(look, caster.getLocation().add(0, 1, 0), direction, THEME, 0.5f, 3f, 9);
        SkillSound.play(caster, "bladeweaver/dash", 1f, 1f);
        return true;
    }

    private Location front() {
        return caster.getLocation().add(direction.clone().multiply(1.3)).add(0, 0.95, 0);
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (!dashing) return;
        Vector position = caster.getLocation().toVector();
        double gone = position.clone().subtract(start.toVector()).setY(0).length();
        boolean blocked = currentTicks > 3 && position.distanceSquared(last) < 0.01;
        SkillModel.flash(look, last.toLocation(caster.getWorld()).add(0, 1, 0), position.clone().add(new Vector(0, 1, 0)),
                THEME, "beam_glow", 1.5f, 7);
        strikeAlong(position);
        last = position;
        if (!dashing) return;
        if (gone >= dashDistance || blocked || currentTicks >= longestDash) {
            stop(direction.clone().multiply(0.25));
            return;
        }
        // The caster gets no slower on the way, but still falls.
        caster.setVelocity(direction.clone().multiply(Math.min(dashSpeed, dashDistance - gone + 0.3))
                .setY(Math.min(0.1, caster.getVelocity().getY())));
        SkillVfx.move(blade, front());
        SkillVfx.move(wave, front());
        SkillModel.pose(wave, new Vector3f(), new Vector3f(1.6f, 2.2f, 2.2f),
                SkillVfx.projectileRotation(direction.clone().multiply(-1)).rotateX(currentTicks * 0.8f), 1);
        if (currentTicks % 2 == 0) SkillModel.ring(look, front(), direction, THEME, 0.5f, 2f, 6);
    }

    /** The whole way since the last tick counts, or fast dashes would jump over enemies. */
    private void strikeAlong(Vector position) {
        BoundingBox lane = BoundingBox.of(last, position.clone().add(direction)).expand(hitboxWidth / 2, 0, hitboxWidth / 2)
                .expand(0, 0.4, 0, 0, 2, 0);
        for (LivingEntity target : caster.getWorld().getNearbyLivingEntities(caster.getLocation(), dashSpeed + 3)) {
            if (!Spellbook.canAttack(caster, target) || !target.getBoundingBox().overlaps(lane)
                    || !struck.add(target.getUniqueId()) || !hit(target, 1, null)) continue;
            showHit(target, new Vector(0, 1, 0), 1.5f);
            uppercut(target);
            launch(target, direction.clone().multiply(0.18), launchHeight, 45);
            SkillSound.play(target, "bladeweaver/launch", 1f, 1f);
            if (isInDemonForm()) continue;
            // The caster rises as well, so that the next blow reaches the target in the air.
            stop(direction.clone().multiply(0.12).setY(0.42));
            return;
        }
    }

    private void uppercut(LivingEntity target) {
        Location at = target.getLocation().add(0, 0.9, 0);
        Quaternionf upright = SkillVfx.projectileRotation(direction).rotateX((float) Math.PI / 2);
        ItemDisplay cut = SkillModel.spawn(look, at, THEME, "crescent", new Vector3f(2.2f), upright);
        var plugin = Spellbook.getInstance().getImplementer();
        plugin.getServer().getScheduler().runTaskLater(plugin, () -> SkillModel.pose(cut, new Vector3f(0, 1.7f, 0),
                new Vector3f(3.8f, 0.05f, 3.8f), new Quaternionf(upright).rotateY(1.5f), 7), 1);
        plugin.getServer().getScheduler().runTaskLater(plugin, cut::remove, 8);
    }

    private void stop(Vector velocity) {
        dashing = false;
        caster.setVelocity(velocity.setY(velocity.getY() == 0 ? caster.getVelocity().getY() : velocity.getY()));
        caster.swingMainHand();
        blade.remove();
        wave.remove();
        SkillModel.ring(look, front(), direction, THEME, 0.6f, 2.8f, 7);
    }
}
