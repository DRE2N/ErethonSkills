package de.erethon.spellbook.spells.assassin.cutthroat;

import de.erethon.papyrus.combat.CombatSource;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.combat.CombatSourceContext;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.traits.DisciplineTrait;
import de.erethon.spellbook.traits.assassin.cutthroat.PackFrenzy;
import de.erethon.spellbook.utils.TargetedParticles;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.BlockDisplay;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.util.Vector;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.List;

/** A blood frenzy: the caster runs faster, weapon hits heal them and cut enemies beside the target as well. */
public class BloodCraze extends CutthroatBaseSpell implements Listener {


    private final double cleavingRange = data.getDouble("cleavingRange", 3.0);
    private final double cleavingDamageMultiplier = data.getDouble("cleavingDamageMultiplier", 0.8);
    private final double castHealBase = data.getDouble("castHealBase", 8.0);
    private final double hitHealBase = data.getDouble("hitHealBase", 1.5);
    private final double playerHealingMultiplier = data.getDouble("playerHealingMultiplier", 0.55);
    private final double bloodAuraRadius = data.getDouble("bloodAuraRadius", 4.0);
    private final double speedDurationMin = data.getDouble("speedDurationMin", 5.0) * 20;
    private final double speedDurationMax = data.getDouble("speedDurationMax", 8.0) * 20;

    private final EffectData speedBoostData = Spellbook.getEffectData("Speed");

    private boolean dealingCleaveDamage;
    private double remainingHitHealing;
    private Telegraph bloodAura;

    public BloodCraze(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        tickInterval = 0;
        keepAliveTicks = (int) Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_MAGICAL, speedDurationMin, speedDurationMax, "speedDuration");
    }

    @Override
    protected boolean onPrecast() {
        if (caster.getTags().contains("assassin.blood_craze")) {
            return false;
        }
        return super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) {
            return false;
        }
        int speedDuration = (int) Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_MAGICAL, speedDurationMin, speedDurationMax, "speedDuration");
        caster.addEffect(caster, speedBoostData, speedDuration, 1);
        double healingPower = Math.min(80, Math.max(0, caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double castHealing = Math.min(caster.getMaxHealth() * 0.2, Spellbook.byHealth(caster, castHealBase + 0.3 * healingPower));
        PackFrenzy pack = DisciplineTrait.find(caster, PackFrenzy.class);
        if (pack == null) {
            caster.heal(HealingContext.isPlayerCombat(caster) ? castHealing * playerHealingMultiplier : castHealing);
            playHealingEffect();
        } else {
            pack.rouse(speedDuration);
        }
        remainingHitHealing = Math.min(caster.getMaxHealth() * 0.25, Spellbook.byHealth(caster, 12 + 0.5 * healingPower));
        playBloodCrazeActivation();
        createBloodAura();
        caster.getTags().add("assassin.blood_craze");
        Bukkit.getPluginManager().registerEvents(this, Spellbook.getInstance().getImplementer());

        return true;
    }

    private void playBloodCrazeActivation() {
        SkillModel.pop(look, middle(caster), THEME, "shell", 3.4f, 0.4f, 8);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 0.5f, (float) bloodAuraRadius * 2, 10);
        SkillModel.scatter(look, middle(caster), new Vector(0, 1, 0), THEME, "shard", 12, 2.2, 1.1, 0.6f, 12);
        SkillSound.play(caster, "cutthroat/craze", 1f, 1f);
    }

    private void createBloodAura() {
        bloodAura = telegraphCircle(caster.getLocation(), bloodAuraRadius).follow(caster).show();
    }

    @Override
    protected void onTickFinish() {
        super.onTickFinish();

        playBloodCrazeEnd();
    }

    @Override
    protected void cleanup() {
        if (bloodAura != null) bloodAura.close();
        super.cleanup();
        HandlerList.unregisterAll(this);
        caster.getTags().remove("assassin.blood_craze");
    }

    private void playBloodCrazeEnd() {
        SkillModel.pop(look, middle(caster), THEME, "shell", 1.6f, 0.05f, 8);
        SkillSound.playTo(caster, "cutthroat/ready", 0.6f, 0.6f);
    }

    @Override
    protected void onTick() {
        super.onTick();
        // A heartbeat that gets faster towards the end.
        int beat = keepAliveTicks - currentTicks > 40 ? 20 : 10;
        if (currentTicks % beat == 0) {
            SkillModel.scatter(look, caster.getLocation().add(0, 0.3, 0), new Vector(0, 1, 0), THEME, "shard", 4, 1.7, 0.7, 0.4f, 12);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConfirmedWeaponHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (dealingCleaveDamage || event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getDamage() <= 0 || !Spellbook.canAttack(caster, target)) {
            return;
        }
        double healingPower = Math.min(80, Math.max(0, caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double healingAmount = Math.min(remainingHitHealing, Spellbook.byHealth(caster, hitHealBase + 0.1 * healingPower));
        remainingHitHealing -= healingAmount;
        if (target instanceof Player || HealingContext.isPlayerCombat(caster)) {
            healingAmount *= playerHealingMultiplier;
        }
        if (healingAmount > 0) {
            caster.heal(healingAmount);
            SkillModel.flash(look, middle(target), middle(caster).toVector(), THEME, "beam_twist", 0.35f, 7);
        }
        double cleavingDamage = event.getDamage() * cleavingDamageMultiplier;
        dealingCleaveDamage = true;
        try {
            for (LivingEntity entity : target.getLocation().getNearbyLivingEntities(cleavingRange)) {
                if (entity != target && entity != caster && Spellbook.canAttack(caster, entity)) {
                    CombatSourceContext.runSpell(this, () -> entity.damage(cleavingDamage, caster, PDamageType.PHYSICAL));
                    playCleavingEffect(entity);
                }
            }
        } finally {
            dealingCleaveDamage = false;
        }
    }

    private void playHealingEffect() {
        SkillModel.scatter(look, middle(caster), new Vector(0, 1, 0), THEME, "shard", 6, 1.3, 0.8, 0.4f, 10);
    }

    private void playCleavingEffect(LivingEntity entity) {
        Vector way = entity.getLocation().toVector().subtract(caster.getLocation().toVector()).setY(0);
        if (way.lengthSquared() < 0.01) way = new Vector(1, 0, 0);
        SkillModel.cut(look, middle(entity), way, THEME, "crescent", 2f, 0.4f, 6);
    }

    @Override
    protected void addSpellPlaceholders() {
        spellAddedPlaceholders.add(Component.text(Spellbook.getGrowingValue(data, caster, null, Attribute.ADVANTAGE_MAGICAL, speedDurationMin, speedDurationMax, "speedDuration") / 20, VALUE_COLOR));
        placeholderNames.add("speedDuration");
    }
}
