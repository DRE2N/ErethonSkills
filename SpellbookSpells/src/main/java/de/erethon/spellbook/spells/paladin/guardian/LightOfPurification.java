package de.erethon.spellbook.spells.paladin.guardian;

import de.erethon.spellbook.AllySupport;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.TelegraphVolume;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.combat.BossControl;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.paladin.guardian.AimedLight;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** A brief, visible cleanse pulse with a useful fallback and a small boss interrupt. */
@AllySupport
public class LightOfPurification extends GuardianBaseSpell {

    private final double radius = data.getDouble("range", 5);
    private final int effectsToRemove = data.getInt("effectsToRemove", 2);
    private final int devotionPerEffect = data.getInt("devotionPerEffect", 5);
    private final double baseHealing = data.getDouble("baseHealing", 7);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.2);
    private final double playerCombatMultiplier = data.getDouble("playerCombatMultiplier", 0.5);
    private final double maximumHealthFraction = data.getDouble("maximumHealthFraction", 0.4);
    private final double lowHealth = data.getDouble("lowHealth", 0.35);
    private final double lowHealthMultiplier = data.getDouble("lowHealthMultiplier", 2);
    private final EffectData resistance = Spellbook.getEffectData("Resistance");

    public LightOfPurification(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
    }

    @Override
    protected boolean onPrecast() {
        return super.onPrecast() && hasEnergy(caster, data);
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        AimedLight aimed = DisciplineTrait.find(caster, AimedLight.class);
        Location center = aimed == null ? caster.getLocation() : aimed.center();
        int charge = aimed == null ? 6 : aimed.charge();
        telegraphCircle(center, radius).volume(TelegraphVolume.PILLAR).charge(charge).show();
        SkillSound.play(center, "guardian/light", 1f, 1f);
        descend(center, charge);
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), () -> {
            if (!caster.isValid() || caster.isDead() || caster.getWorld() != center.getWorld()) return;
            boolean reachesCaster = aimed == null
                    || caster.getLocation().distanceSquared(center) <= radius * radius;
            int removed = reachesCaster ? cleanseAndHeal(caster) : 0;
            int allies = 0;
            int enemies = 0;
            for (LivingEntity entity : center.getNearbyLivingEntities(radius)) {
                if (entity == caster || !entity.isValid() || !caster.hasLineOfSight(entity)
                        || entity.getLocation().distanceSquared(center) > radius * radius) continue;
                if (Spellbook.canAttack(caster, entity)) {
                    if (enemies++ < 8) strike(entity);
                } else if (isAlly(entity) && allies++ < 8) {
                    removed += cleanseAndHeal(entity);
                }
            }
            caster.setEnergy(Math.min(caster.getMaxEnergy(), caster.getEnergy()
                    + Math.min(10, removed * devotionPerEffect)));
            SkillModel.ring(look, center.clone().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 1f, (float) radius * 2, 11);
            SkillModel.pop(look, center.clone().add(0, 0.6, 0), THEME, "shell", 0.6f, (float) radius * 1.6f, 8);
            SkillSound.play(center, "guardian/purify", 1f, 1f);
        }, charge);
        return true;
    }

    /** The light falls from above and widens when it arrives. */
    private void descend(Location center, int charge) {
        Quaternionf upright = SkillVfx.projectileRotation(new Vector(0, 1, 0));
        ItemDisplay pillar = SkillModel.spawn(look, center.clone().add(0, 5, 0), THEME, "pillar", new Vector3f(10, 0.3f, 0.3f), upright);
        var plugin = Spellbook.getInstance().getImplementer();
        float wide = (float) radius * 1.3f;
        Bukkit.getScheduler().runTaskLater(plugin, () -> SkillModel.pose(pillar, new Vector3f(), new Vector3f(10, wide, wide), upright, charge), 1);
        Bukkit.getScheduler().runTaskLater(plugin, () -> SkillModel.pose(pillar, new Vector3f(), new Vector3f(12, 0.02f, 0.02f),
                new Quaternionf(upright).rotateX(1.5f), 10), charge + 2);
        Bukkit.getScheduler().runTaskLater(plugin, pillar::remove, charge + 13);
    }

    private int cleanseAndHeal(LivingEntity ally) {
        List<EffectData> negative = new ArrayList<>();
        for (SpellEffect effect : new ArrayList<>(ally.getEffects())) {
            if (effect.data == null || effect.data.isPositive() || negative.contains(effect.data)) continue;
            negative.add(effect.data);
            if (negative.size() == effectsToRemove) break;
        }
        negative.forEach(ally::removeEffect);
        double healingPower = Math.min(100, Math.max(0,
                caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double heal = Spellbook.byHealth(caster, baseHealing + healingPower * healingPowerCoefficient);
        if (HealingContext.isPlayerCombat(caster, ally)) heal *= playerCombatMultiplier;
        if (ally.getHealth() < ally.getMaxHealth() * lowHealth) heal *= lowHealthMultiplier;
        CombatSourceContext.heal(this, ally, Math.min(heal, ally.getMaxHealth() * maximumHealthFraction));
        if (resistance != null) ally.addEffect(caster, resistance, 40, 1);
        showHeal(ally);
        return negative.size();
    }

    private void strike(LivingEntity enemy) {
        double damage = Spellbook.getVariedAttributeBasedDamage(data, caster, enemy, true,
                Attribute.ADVANTAGE_MAGICAL);
        double before = enemy.getHealth() + enemy.getAbsorptionAmount();
        CombatSourceContext.runSpell(this, () -> enemy.damage(damage, caster, PDamageType.MAGIC));
        if (enemy.getHealth() + enemy.getAbsorptionAmount() < before) {
            BossControl.apply(caster, enemy, 30);
            SkillModel.scatter(look, middle(enemy), new Vector(0, 1, 0), THEME, "shard", 7, 1.8, 0.8, 0.5f, 9);
        }
    }
}
