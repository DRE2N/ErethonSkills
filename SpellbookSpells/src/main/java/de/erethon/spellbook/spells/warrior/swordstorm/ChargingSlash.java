package de.erethon.spellbook.spells.warrior.swordstorm;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.warrior.swordstorm.EchoingSlash;
import de.erethon.spellbook.traits.warrior.swordstorm.Slipstream;
import de.erethon.spellbook.traits.warrior.swordstorm.StormRun;
import de.erethon.spellbook.traits.warrior.swordstorm.WideSweep;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

/** A shown grounded sword lane that rewards an earned sprint approach. */
public class ChargingSlash extends SwordstormBaseSpell {

    private static final Color SPRINT_COLOR = Color.fromRGB(0xFF8A3C);
    private static final int CHARGE = 4;
    private static final int MAX_TARGETS = 5;

    private final double range = data.getDouble("range", 4.5);
    private final double laneHalfWidth = data.getDouble("laneHalfWidth", 0.8);

    public ChargingSlash(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        Location origin = caster.getLocation();
        Vector direction = origin.getDirection().setY(0);
        if (direction.lengthSquared() < 0.01) direction.setZ(1);
        direction.normalize();
        boolean sprinting = caster instanceof Player player && player.isSprinting();
        Vector committed = direction.clone();

        WideSweep sweep = DisciplineTrait.find(caster, WideSweep.class);
        StormRun run = DisciplineTrait.find(caster, StormRun.class);
        EchoingSlash echo = DisciplineTrait.find(caster, EchoingSlash.class);
        Slipstream slipstream = sprinting ? DisciplineTrait.find(caster, Slipstream.class) : null;
        // The wind of the sprint goes to the allies instead of the blade.
        boolean strong = sprinting && slipstream == null;

        int charge = run != null ? run.charge() : CHARGE;
        double reach = sweep != null ? sweep.range() : run != null ? run.range() : range;
        if (sweep != null) {
            telegraphCone(origin, reach, sweep.angle(), committed)
                    .color(strong ? SPRINT_COLOR : null).charge(charge).show();
        } else {
            telegraphLane(origin, committed, reach, laneHalfWidth * 2)
                    .volume(strong ? TelegraphVolume.LIGHTNING : TelegraphVolume.NONE)
                    .color(strong ? SPRINT_COLOR : null).charge(charge).show();
        }
        SkillSound.play(caster, "swordstorm/draw", 0.8f, strong ? 0.9f : 1.1f);
        if (run != null) run.brace();
        if (slipstream != null) slipstream.open(origin, committed);

        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> {
            if (!canStrike(origin) || caster.getLocation().distanceSquared(origin) > 9) return;
            showSlash(origin, committed, reach, strong, sweep != null);
            if (sweep != null) {
                strike(inCone(origin, committed, reach, sweep.angle()), sweep.targets(), committed,
                        strong, sweep.factor(), false);
            } else if (run != null) {
                strike(inLane(origin, committed, reach), Math.max(MAX_TARGETS, run.targets()), committed, strong, 1, true);
                run.run(committed);
            } else if (echo != null) {
                strike(inLane(origin, committed, reach), MAX_TARGETS, committed, strong, echo.firstHit(), true);
                echo.echo(origin, committed, laneHalfWidth * 2, (echoReach, factor) -> {
                    if (canStrike(origin)) {
                        strike(inLane(origin, committed, echoReach), MAX_TARGETS, committed, strong, factor, true);
                    }
                });
            } else {
                strike(inLane(origin, committed, reach), MAX_TARGETS, committed, strong, 1, true);
            }
        }, charge);
        return true;
    }

    /** The body goes along with the cut, more so out of a sprint. */
    private void showSlash(Location origin, Vector direction, double reach, boolean strong, boolean wide) {
        caster.swingMainHand();
        if (caster.isOnGround() && !caster.isSneaking()) caster.setVelocity(direction.clone().multiply(strong ? 0.75 : 0.35).setY(0.08));
        Location middle = origin.clone().add(0, 1.1, 0).add(direction.clone().multiply(reach * (wide ? 0.35 : 0.45)));
        SkillModel.cut(look, middle, direction, THEME, "sweep", (float) reach * (wide ? 1.7f : 1.1f), wide ? 5 : strong ? -35 : 25, 7);
        if (!wide) {
            SkillModel.cut(look, middle.clone().add(direction), direction, THEME, "crescent", (float) reach * 0.8f, strong ? 35 : 90, 7);
            SkillModel.flash(look, origin.clone().add(0, 1, 0).add(direction), origin.toVector().add(new Vector(0, 1, 0)).add(direction.clone().multiply(reach)),
                    THEME, "beam_glow", strong ? 1.4f : 0.8f, 7);
        }
        if (strong) SkillModel.ring(look, origin.clone().add(0, 1, 0).add(direction.clone().multiply(1.2)), direction, THEME, 0.4f, 3.4f, 8);
        SkillSound.play(caster, strong ? "swordstorm/storm" : "swordstorm/slash", 1f, 1f);
    }

    private boolean canStrike(Location origin) {
        return caster.isValid() && !caster.isDead() && caster.getWorld() == origin.getWorld();
    }

    private List<LivingEntity> inLane(Location origin, Vector direction, double reach) {
        return inReach(origin, reach).filter(entity -> {
            Vector offset = entity.getLocation().toVector().subtract(origin.toVector()).setY(0);
            double forward = offset.dot(direction);
            double side = offset.clone().subtract(direction.clone().multiply(forward)).length();
            return forward > 0 && forward <= reach && side <= laneHalfWidth;
        }).toList();
    }

    private List<LivingEntity> inCone(Location origin, Vector direction, double reach, double angle) {
        double least = Math.cos(Math.toRadians(angle / 2));
        return inReach(origin, reach).filter(entity -> {
            Vector offset = entity.getLocation().toVector().subtract(origin.toVector()).setY(0);
            double distance = offset.length();
            return distance <= reach && (distance < 0.3 || offset.dot(direction) / distance >= least);
        }).toList();
    }

    private Stream<LivingEntity> inReach(Location origin, double reach) {
        return caster.getWorld().getNearbyLivingEntities(origin, reach, 2.5, reach).stream()
                .filter(entity -> entity != caster && Spellbook.canAttack(caster, entity) && caster.hasLineOfSight(entity))
                .sorted(Comparator.comparingDouble(entity -> entity.getLocation().distanceSquared(origin)));
    }

    private void strike(List<LivingEntity> targets, int most, Vector direction, boolean sprinting,
                        double factor, boolean push) {
        targets.stream().limit(most).forEach(target -> strike(target, direction, sprinting, factor, push));
    }

    private void strike(LivingEntity target, Vector direction, boolean sprinting, double factor, boolean push) {
        double damage = factor * Spellbook.getVariedAttributeBasedDamage(data, caster, target, true,
                Attribute.ADVANTAGE_PHYSICAL, sprinting ? "sprintingDamage" : "normalDamage");
        double before = target.getHealth() + target.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> target.damage(damage, caster, PDamageType.PHYSICAL));
        if (target.getHealth() + target.getAbsorptionAmount() >= before) return;
        BossControl.apply(caster, target, sprinting ? 35 : 25);
        if (push) Spellbook.push(caster, target, target.getVelocity().add(direction.clone().multiply(0.22)));
        showHit(target, direction, sprinting ? 1.4f : 1);
        SkillSound.play(target, "swordstorm/hit", 0.9f, sprinting ? 0.9f : 1.1f);
    }
}
