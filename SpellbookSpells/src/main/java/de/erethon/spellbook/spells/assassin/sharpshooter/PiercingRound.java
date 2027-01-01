package de.erethon.spellbook.spells.assassin.sharpshooter;

import de.erethon.spellbook.combat.SkillField;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.ShotCatcher;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import de.erethon.spellbook.utils.ShotPath;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

import java.util.Comparator;
import java.util.List;

/**
 * Spends Focus on a shot that goes through everyone in its way at once. Cast while aiming, the charge goes into it.
 * A headshot gives part of the Focus back.
 */
public class PiercingRound extends SharpshooterBaseSpell {


    private final double lanceRange = data.getDouble("lanceRange", 40);
    private final double lanceWidth = data.getDouble("lanceWidth", 0.7);
    private final double headshotRangeFromEye = data.getDouble("headshotRangeFromEye", 0.5);
    private final double headshotMultiplier = data.getDouble("headshotMultiplier", 1.5);
    private final double focusRefundPercentage = data.getDouble("focusRefundPercentage", 0.5);
    private final double aimBonus = data.getDouble("aimBonus", 0.5);
    private final int maxTargets = data.getInt("maxTargets", 5);

    public PiercingRound(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = 2;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        SharpshooterBasicAttack attack = SharpshooterBasicAttack.of(caster);
        double charge = attack == null ? 0 : attack.takeCharge();
        Location eye = caster.getEyeLocation();
        ShotPath path = ShotPath.trace(eye, eye.getDirection(), lanceRange);
        boolean headshot = false;
        List<Vector> corners = path.corners();
        int left = maxTargets;
        SkillField.Crossing fire = null;
        for (int i = 1; i < corners.size() && left > 0; i++) {
            Location from = corners.get(i - 1).toLocation(eye.getWorld());
            Vector span = corners.get(i).clone().subtract(corners.get(i - 1));
            double length = span.length();
            if (length < 0.01) continue;
            Vector direction = span.multiply(1 / length);
            boolean lit = fire != null;
            if (!lit) fire = SkillField.crossed(SkillField.Kind.FIRE, caster, from, direction, length);
            for (LivingEntity target : targets(from, direction, length)) {
                if (left-- <= 0) break;
                double before = target.getHealth() + target.getAbsorptionAmount();
                headshot |= hit(target, from, direction, length, charge);
                if (fire == null || target.getHealth() + target.getAbsorptionAmount() >= before) continue;
                // Only those behind the fire burn.
                double along = middle(target).toVector().subtract(from.toVector()).dot(direction);
                if (lit || along + target.getWidth() / 2 >= fire.distance()) {
                    SharpshooterBasicAttack.setAlight(caster, target, fire, middle(target));
                }
            }
            ShotCatcher.Hit caught = ShotCatcher.first(caster, from, direction, length);
            if (caught != null) caught.catcher().caught(caster, 1);
        }
        if (headshot) caster.addEnergy((int) Math.round(energyCost * focusRefundPercentage));
        show(path, charge);
        return true;
    }

    private List<LivingEntity> targets(Location from, Vector direction, double length) {
        BoundingBox around = BoundingBox.of(from.toVector(), from.toVector().add(direction.clone().multiply(length))).expand(2);
        return from.getWorld().getNearbyEntities(around, entity -> entity instanceof LivingEntity living
                        && Spellbook.canAttack(caster, living) && living.getBoundingBox().expand(lanceWidth / 2)
                        .rayTrace(from.toVector(), direction, length) != null)
                .stream().map(LivingEntity.class::cast)
                .sorted(Comparator.comparingDouble(entity -> entity.getLocation().distanceSquared(from))).toList();
    }

    private boolean hit(LivingEntity target, Location from, Vector direction, double length, double charge) {
        boolean headshot = SharpshooterBasicAttack.isHeadshot(target, from, direction, headshotRangeFromEye, length);
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_MAGICAL)
                * (1 + aimBonus * charge) * (headshot ? headshotMultiplier : 1);
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.MAGIC));
        if (target.getHealth() + target.getAbsorptionAmount() >= before) return false;
        BossControl.apply(caster, target, headshot ? 25 : 15);
        Location at = headshot ? target.getEyeLocation() : target.getLocation().add(0, target.getHeight() * 0.6, 0);
        if (headshot) {
            SharpshooterBasicAttack.showHeadshot(caster, target, at, direction, 1.6f);
        } else {
            SkillSound.playTo(caster, "sharpshooter/hit", 1f, 0.8f);
            SkillModel.ring(look, at, direction, SharpshooterBasicAttack.THEME, 0.3f, 2.2f, 8);
        }
        SkillModel.scatter(look, at, direction, SharpshooterBasicAttack.THEME, "shard", 8, 3, 0.4, 0.7f, 10);
        return headshot;
    }

    private void show(ShotPath path, double charge) {
        Location muzzle = SharpshooterBasicAttack.muzzle(caster);
        float size = 1 + 0.5f * (float) charge;
        SkillSound.play(caster.getEyeLocation(), "sharpshooter/pierce", 2.2f, 1.05f - 0.13f * (float) charge);
        List<Vector> corners = path.corners();
        Location from = muzzle;
        for (int i = 1; i < corners.size(); i++) {
            Vector to = corners.get(i);
            if (to.distanceSquared(from.toVector()) < 0.01) continue;
            SkillModel.flash(look, from, to, SharpshooterBasicAttack.THEME, "beam", 0.75f * size, 9);
            SkillModel.flash(look, from, to, SharpshooterBasicAttack.THEME, "beam_glow", 2.2f * size, 12);
            SkillModel.flash(look, from, to, SharpshooterBasicAttack.THEME, "beam_twist", 1.1f * size, 14);
            from = to.toLocation(muzzle.getWorld());
        }
        Vector direction = caster.getEyeLocation().getDirection();
        SkillModel.ring(look, muzzle, direction, SharpshooterBasicAttack.THEME, 0.3f, 2.8f * size, 9);
        for (double distance = 4; distance < path.length() - 1; distance += 5) {
            Vector axis = path.at(distance + 0.5).subtract(path.at(distance - 0.5));
            SkillModel.ring(look, path.at(distance).toLocation(muzzle.getWorld()), axis, SharpshooterBasicAttack.THEME,
                    0.4f, 2.4f * size, 9 + (int) (distance / 6));
        }
        SkillModel.ring(look, from, direction, SharpshooterBasicAttack.THEME, 0.3f, 3.2f * size, 9);
        SkillModel.scatter(look, from, direction.clone().multiply(-1), SharpshooterBasicAttack.THEME, "shard", 10, 2.4, 0.9, 0.6f, 10);
        caster.swingMainHand();
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text((int) Math.round(focusRefundPercentage * 100), VALUE_COLOR));
        placeholderNames.add("refundPercent");
        spellAddedPlaceholders.add(Component.text((int) Math.round(aimBonus * 100), VALUE_COLOR));
        placeholderNames.add("aimBonusPercent");
    }
}
