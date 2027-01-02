package de.erethon.spellbook.spells.assassin.sharpshooter;

import de.erethon.spellbook.spells.vfx.SkillVfx;
import de.erethon.spellbook.utils.SafeLanding;
import org.bukkit.Bukkit;
import de.erethon.spellbook.combat.SkillField;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.ShotCatcher;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.assassin.sharpshooter.SharpshooterBasicAttack;
import de.erethon.spellbook.utils.ShotPath;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Three rims of light line up within a moment, then a lance of light goes through everyone in its way at once and pushes the caster
 * back if they are in the air. Cast while aiming, the charge goes into it. A headshot gives part of the Focus back. Whoever
 * is in the air or off balance is always hit in the head. A kill gives all the Focus back, and the next one is ready at once.
 */
public class PiercingRound extends SharpshooterBaseSpell {

    private static final double RECOIL = 0.55;

    private final double lanceRange = data.getDouble("lanceRange", 40);
    private final double lanceWidth = data.getDouble("lanceWidth", 0.7);
    private final double headshotRangeFromEye = data.getDouble("headshotRangeFromEye", 0.5);
    private final double headshotMultiplier = data.getDouble("headshotMultiplier", 1.5);
    private final double focusRefundPercentage = data.getDouble("focusRefundPercentage", 0.5);
    private final double aimBonus = data.getDouble("aimBonus", 0.5);
    private final int maxTargets = data.getInt("maxTargets", 5);
    private final int windup = Math.max(1, data.getInt("windup", 3));
    private double charge;
    /** A triangle, a square and a hexagon that the shot goes through. */
    private static final String[] FRAMES = {"frame_3", "frame_4", "frame_6"};
    private static final double[] FRAME_DISTANCE = {1.3, 2.1, 3.1};
    private static final float[] FRAME_SIZE = {0.7f, 1.05f, 1.5f};
    private static final double FRAME_SLIDE = 9;
    private final List<ItemDisplay> frames = new ArrayList<>();
    private boolean fired;
    private boolean killed;
    private int struck;

    public PiercingRound(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = windup + 2;
    }

    @Override
    protected int castTicks() {
        return fired ? 0 : windup;
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        SharpshooterBasicAttack attack = SharpshooterBasicAttack.of(caster);
        charge = attack == null ? 0 : attack.takeCharge();
        SkillSound.play(caster, "sharpshooter/ready", 0.9f, 0.7f);
        align();
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (fired) return;
        // In the air the caster hangs still, so that the shot counts.
        if (!caster.isOnGround()) caster.setVelocity(new Vector(0, 0.04, 0));
        if (currentTicks < windup) {
            align();
            return;
        }
        fired = true;
        align();
        release();
        fire();
    }

    /** They fall into the line of sight, one in each tick. */
    private void align() {
        Location eye = caster.getEyeLocation();
        Vector way = eye.getDirection();
        Quaternionf turn = SkillVfx.projectileRotation(way);
        int count = fired ? FRAMES.length : Math.min(FRAMES.length, FRAMES.length * (currentTicks + 1) / windup);
        while (frames.size() < count) {
            int next = frames.size();
            frames.add(trackVfx(SkillModel.spawn(look, eye.clone().add(way.clone().multiply(FRAME_DISTANCE[next])), SharpshooterBasicAttack.THEME,
                    FRAMES[next], new Vector3f(FRAME_SIZE[next] * 1.6f), turn)));
        }
        for (int i = 0; i < frames.size(); i++) {
            SkillVfx.move(frames.get(i), eye.clone().add(way.clone().multiply(FRAME_DISTANCE[i])));
            SkillModel.pose(frames.get(i), new Vector3f(), new Vector3f(FRAME_SIZE[i]), turn, 1);
        }
    }

    /** The shot takes them along. They outlive the skill, which is over at once. */
    private void release() {
        Vector way = caster.getEyeLocation().getDirection();
        for (int i = 0; i < frames.size(); i++) {
            SkillModel.fly(look, caster.getEyeLocation().add(way.clone().multiply(FRAME_DISTANCE[i])), way.clone().multiply(FRAME_SLIDE * (i + 1) / FRAMES.length),
                    SharpshooterBasicAttack.THEME, FRAMES[i], FRAME_SIZE[i], FRAME_SIZE[i] * 1.5f, 5);
            frames.get(i).remove();
        }
        frames.clear();
    }

    private void fire() {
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
        if (killed) {
            caster.addEnergy(energyCost);
            hasten(caster, data, data.getInt("cooldown", 0) * 1000L);
            SkillSound.playTo(caster, "sharpshooter/ready", 1f, 1.3f);
        } else if (headshot) {
            caster.addEnergy((int) Math.round(energyCost * focusRefundPercentage));
        }
        show(path, charge);
        if (caster.isOnGround() || caster.isSneaking()) return;
        Vector back = eye.getDirection().multiply(-RECOIL);
        caster.setVelocity(back.setY(Math.max(back.getY(), 0.2)));
        SafeLanding.grant(caster);
    }

    private List<LivingEntity> targets(Location from, Vector direction, double length) {
        BoundingBox around = BoundingBox.of(from.toVector(), from.toVector().add(direction.clone().multiply(length))).expand(2 + SharpshooterBasicAttack.MOST_LAG);
        return from.getWorld().getNearbyEntities(around, entity -> entity instanceof LivingEntity living
                        && Spellbook.canAttack(caster, living) && SharpshooterBasicAttack.seenBody(caster, living).expand(lanceWidth / 2)
                        .rayTrace(from.toVector(), direction, length) != null)
                .stream().map(LivingEntity.class::cast)
                .sorted(Comparator.comparingDouble(entity -> entity.getLocation().distanceSquared(from))).toList();
    }

    private boolean hit(LivingEntity target, Location from, Vector direction, double length, double charge) {
        boolean headshot = openings().isAirborne(target) || openings().isOffBalance(target)
                || SharpshooterBasicAttack.isHeadshot(caster, target, from, direction, headshotRangeFromEye, length);
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, target, true, Attribute.ADVANTAGE_MAGICAL)
                * (1 + aimBonus * charge) * (headshot ? headshotMultiplier : 1) * opening(target);
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.MAGIC));
        if (target.getHealth() + target.getAbsorptionAmount() >= before) return false;
        finisher(target);
        killed |= target.isDead();
        float tone = 0.8f + 0.15f * struck;
        // One after the other, or nobody could count them.
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(),
                () -> SkillSound.playTo(caster, "sharpshooter/hit", 1f, tone), struck++ * 2L);
        BossControl.apply(caster, target, headshot ? 25 : 15);
        Location at = headshot ? target.getEyeLocation() : target.getLocation().add(0, target.getHeight() * 0.6, 0);
        impact(target, direction, headshot ? Impact.HEAVY : Impact.MEDIUM);
        if (headshot) {
            SharpshooterBasicAttack.showHeadshot(caster, target, at, direction, 1.6f);
        } else {
            SkillModel.ring(look, at, direction, SharpshooterBasicAttack.THEME, 0.3f, 2.2f, 8);
        }
        SkillModel.scatter(look, at, direction, SharpshooterBasicAttack.THEME, "shard", 8, 3, 0.4, 0.7f, 10);
        return headshot;
    }

    private void show(ShotPath path, double charge) {
        Location tip = SharpshooterBasicAttack.seekerTip(caster);
        float size = 1 + 0.5f * (float) charge;
        SkillSound.play(caster.getEyeLocation(), "sharpshooter/pierce", 2.2f, 1.05f - 0.13f * (float) charge);
        List<Vector> corners = path.corners();
        Location from = tip;
        for (int i = 1; i < corners.size(); i++) {
            Vector to = corners.get(i);
            if (to.distanceSquared(from.toVector()) < 0.01) continue;
            SkillModel.flash(look, from, to, SharpshooterBasicAttack.THEME, "beam", 0.75f * size, 9);
            SkillModel.flash(look, from, to, SharpshooterBasicAttack.THEME, "beam_glow", 2.2f * size, 12);
            SkillModel.flash(look, from, to, SharpshooterBasicAttack.THEME, "beam_twist", 1.1f * size, 14);
            from = to.toLocation(tip.getWorld());
        }
        Vector direction = caster.getEyeLocation().getDirection();
        for (double distance = 4; distance < path.length() - 1; distance += 5) {
            Vector axis = path.at(distance + 0.5).subtract(path.at(distance - 0.5));
            SkillModel.ring(look, path.at(distance).toLocation(tip.getWorld()), axis, SharpshooterBasicAttack.THEME,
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
