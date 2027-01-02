package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.AllySupport;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;

import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import de.erethon.spellbook.spells.vfx.FlatSign;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillProp;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.paladin.guardian.AimedLight;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Slams a lantern into the ground. Its light heals and cleanses allies, and throws enemies out of their windups. Every
 * effect it takes off flies to the shield of the caster and lights a stud there. With Aimed Light it is thrown, stays,
 * and helps everyone who comes to it.
 */
@AllySupport
public class LightOfPurification extends GuardianBaseSpell {

    private static final int SLAM_TICKS = 3;
    private static final int AFTERGLOW = 12;
    private static final double AHEAD = 1.8;
    private static final int MOST_TARGETS = 8;
    private static final int MOST_DEVOTION = 10;

    private final double radius = data.getDouble("range", 5);
    private final int effectsToRemove = data.getInt("effectsToRemove", 2);
    private final int devotionPerEffect = data.getInt("devotionPerEffect", 5);
    private final double baseHealing = data.getDouble("baseHealing", 7);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.2);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.5);
    private final double maximumHealthFraction = data.getDouble("maximumHealthFraction", 0.4);
    private final double lowHealth = data.getDouble("lowHealth", 0.35);
    private final double lowHealthMultiplier = data.getDouble("lowHealthMultiplier", 2);
    private final int setBackTicks = data.getInt("setBackTicks", 12);
    private final int resistanceTicks = data.getInt("resistanceTicks", 20);
    private final EffectData resistance = Spellbook.getEffectData("Resistance");
    private final AimedLight aimed = DisciplineTrait.find(caster, AimedLight.class);
    private final int charge = aimed == null ? SLAM_TICKS : aimed.charge();
    private final int stay = aimed == null ? 0 : aimed.stay();
    private static final double STAND_HEIGHT = 0.8;
    private final Set<LivingEntity> helped = new HashSet<>();
    private Location center;
    private Location hand;
    private SkillProp lantern;
    private SkillProp stand;
    private int removed;
    private int arrived;
    private int told;

    public LightOfPurification(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = charge + stay + AFTERGLOW + LIGHT_TICKS * 2;
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        center = aimed == null ? inFront() : aimed.center();
        center.setRotation(0, 0);
        hand = caster.getLocation().add(ahead().multiply(0.9)).add(0, 2.2, 0);
        lantern = model("purification_lantern", hand, 0.85);
        caster.swingMainHand();
        telegraphCircle(center, radius).charge(charge).show();
        SkillSound.play(caster, "guardian/light", 1f, aimed == null ? 1.2f : 1f);
        return true;
    }

    /** A step ahead, unless there is a wall. */
    private Location inFront() {
        Location at = caster.getLocation().add(ahead().multiply(AHEAD));
        if (!at.clone().add(0, 1, 0).getBlock().isPassable()) at = caster.getLocation();
        Location ground = floor(at);
        return Math.abs(ground.getY() - caster.getY()) > 2 ? floor(caster.getLocation()) : ground;
    }

    @Override
    protected void onTick() {
        super.onTick();
        if (center == null) return;
        if (currentTicks < charge) {
            double done = currentTicks / (double) charge;
            Location at = hand.clone().add(foot().subtract(hand).multiply(aimed == null ? done * done : done));
            lantern.move(at.add(0, Math.sin(done * Math.PI) * (aimed == null ? 0.5 : 2.5), 0));
        } else if (currentTicks == charge) {
            slam();
        } else if (currentTicks < charge + stay) {
            if (currentTicks % 5 == 0) welcome();
            if ((currentTicks - charge) % 20 == 0) SkillModel.ring(look, center.clone().add(0, 0.25, 0), new Vector(0, 1, 0), THEME, 0.8f, (float) radius * 2, 14);
        } else if (currentTicks == charge + Math.max(stay, 5)) {
            lantern.end();
            if (stand != null) stand.end();
        }
    }

    /** Where the lantern comes to stand. The thrown one gets a stand. */
    private Location foot() {
        return center.clone().add(0, aimed == null ? 0 : STAND_HEIGHT, 0);
    }

    private void slam() {
        if (aimed != null) stand = model("beacon_stand", center, 1);
        lantern.move(foot());
        lantern.play("slam", 9, "lit");
        telegraphCircle(center, radius).strike(12).show();
        SkillSound.play(center, "guardian/purify", 1f, 1f);
        SkillSound.play(center, "guardian/block", 0.8f, 0.7f);
        welcome();
        int count = 0;
        for (LivingEntity enemy : enemies(center, radius, 3)) {
            if (count++ == MOST_TARGETS) break;
            strike(enemy);
        }
        if (!helped.isEmpty()) triggerTraits(helped);
    }

    /** Helps everyone who is in the light and was not helped yet. */
    private void welcome() {
        for (LivingEntity ally : center.getNearbyLivingEntities(radius, 3, radius, this::isAlly)) {
            if (helped.size() >= MOST_TARGETS + 1 || ally.getLocation().distanceSquared(center) > radius * radius || !helped.add(ally)) continue;
            cleanseAndHeal(ally);
        }
    }

    private void cleanseAndHeal(LivingEntity ally) {
        List<EffectData> negative = new ArrayList<>();
        for (SpellEffect effect : new ArrayList<>(ally.getEffects())) {
            if (effect.data == null || effect.data.isPositive() || negative.contains(effect.data)) continue;
            negative.add(effect.data);
            if (negative.size() == effectsToRemove) break;
        }
        for (EffectData effect : negative) {
            ally.removeEffect(effect);
            // One after the other, so that they can be counted.
            lightToShield(ally, 2 * removed++, this::lightArrived);
        }
        if (!negative.isEmpty()) SkillModel.scatter(look.shared(), middle(ally), new Vector(0, 1, 0), THEME, "shard", 3, 1.2, 1, 0.3f, 8);
        double power = Math.clamp(caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue(), 0, 100);
        double heal = byHealth(baseHealing + power * healingPowerCoefficient);
        if (HealingContext.isPlayerCombat(caster, ally)) heal *= playerCombatMultiplier;
        if (ally.getHealth() < ally.getMaxHealth() * lowHealth) heal *= lowHealthMultiplier;
        CombatSourceContext.heal(this, ally, Math.min(heal, ally.getMaxHealth() * maximumHealthFraction));
        ward(ally);
        showHeal(ally);
        SkillModel.flash(look.shared(), center.clone().add(0, 1, 0), middle(ally).toVector(), THEME, "beam_twist", 0.25f, 6);
        if (ally != caster) tell("guardian/heal", ++told);
    }

    /** For a moment nothing harmful sticks. The outline shows everybody how long. */
    private void ward(LivingEntity ally) {
        if (resistance == null || resistanceTicks <= 0) return;
        ally.addEffect(caster, resistance, resistanceTicks, 1);
        FlatSign.carry(look.shared(), ally, THEME, "ring_0", (float) Math.max(1.6, ally.getHeight() * 1.15),
                -ally.getHeight() * 0.5, resistanceTicks, () -> true).across();
    }

    private void lightArrived() {
        int devotion = Math.min(devotionPerEffect, MOST_DEVOTION - devotionPerEffect * arrived++);
        if (devotion > 0) caster.addEnergy(devotion);
        ShieldStuds.light(caster, 1);
    }

    private void strike(LivingEntity enemy) {
        if (!hit(enemy, 1, Attribute.ADVANTAGE_MAGICAL, PDamageType.MAGIC)) return;
        BossControl.apply(caster, enemy, 30);
        Vector out = enemy.getLocation().toVector().subtract(center.toVector()).setY(0);
        impact(enemy, out.lengthSquared() < 0.05 ? ahead() : out, Impact.MEDIUM);
        SkillModel.scatter(look, middle(enemy), new Vector(0, 1, 0), THEME, "shard", 3, 1.5, 0.8, 0.4f, 8);
        if (setBack(enemy)) {
            SkillModel.ring(look, enemy.getEyeLocation(), new Vector(0, 1, 0), THEME, 1.2f, 0.3f, 7);
            SkillSound.play(enemy, "guardian/turn", 0.8f, 1.2f);
        }
    }

    /** Blinded in the middle of a blow: it comes, but later. Players lose less time. */
    private boolean setBack(LivingEntity enemy) {
        if (!Spellbook.canHinder(caster, enemy)) return false;
        boolean any = false;
        for (SpellbookSpell spell : enemy.getActiveSpells().toArray(SpellbookSpell[]::new)) {
            if (!(spell instanceof SpellbookBaseSpell cast) || cast.windupLeft() == 0) continue;
            cast.pause(enemy instanceof Player ? setBackTicks / 2 : setBackTicks);
            any = true;
        }
        return any;
    }
}
