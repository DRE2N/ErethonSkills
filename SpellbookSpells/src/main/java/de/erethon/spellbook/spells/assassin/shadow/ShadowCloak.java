package de.erethon.spellbook.spells.assassin.shadow;

import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.HealingContext;
import org.bukkit.Bukkit;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.ItemStack;
import org.bukkit.potion.PotionEffect;
import org.bukkit.potion.PotionEffectType;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Visible withdrawal with timed effects that expire even if spell cleanup is interrupted. */
public class ShadowCloak extends ShadowBaseSpell implements Listener {

    private static final EquipmentSlot[] VISIBLE_SLOTS = {EquipmentSlot.HAND, EquipmentSlot.OFF_HAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static final Map<UUID, ShadowCloak> ACTIVE_CLOAKS = new HashMap<>();

    private final double baseHealing = data.getDouble("baseHealing", 18);
    private final double healingPowerCoefficient = data.getDouble("healingPowerCoefficient", 0.35);
    private final double playerCombatHealingMultiplier = data.getDouble("playerCombatHealingMultiplier", 0.6);
    private double pulseHealing;
    private double laterPulseMultiplier = 1.0;
    private int pulses;
    private PotionEffect previousInvisible;
    private PotionEffect previousGlowing;
    private boolean active;

    public ShadowCloak(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = 60;
        tickInterval = 1;
    }

    @Override
    protected boolean onPrecast() {
        ShadowCloak existing = ACTIVE_CLOAKS.get(caster.getUniqueId());
        return (existing == null || !existing.active) && super.onPrecast();
    }

    @Override
    public boolean onCast() {
        if (!super.onCast()) return false;
        active = true;
        ACTIVE_CLOAKS.put(caster.getUniqueId(), this);
        previousInvisible = caster.getPotionEffect(PotionEffectType.INVISIBILITY);
        previousGlowing = caster.getPotionEffect(PotionEffectType.GLOWING);
        // Repair flags left behind by the old Cloak implementation on an existing character.
        if (previousInvisible == null && caster.isInvisible()) caster.setInvisible(false);
        if (previousGlowing == null && caster.isGlowing()) caster.setGlowing(false);
        // Potion effects expire on their own if the spell instance stops ticking unexpectedly.
        caster.addPotionEffect(new PotionEffect(PotionEffectType.INVISIBILITY, keepAliveTicks, 0, true, false, false));
        caster.removePotionEffect(PotionEffectType.GLOWING);
        hideEquipment();
        Bukkit.getScheduler().runTaskLater(Spellbook.getInstance().getImplementer(), this::endCloak,
                keepAliveTicks);
        double healingPower = caster.getAttribute(Attribute.STAT_HEALINGPOWER) == null ? 0
                : Math.max(0, Math.min(80, caster.getAttribute(Attribute.STAT_HEALINGPOWER).getValue()));
        double totalHealing = baseHealing + healingPower * healingPowerCoefficient;
        if (HealingContext.isPlayerCombat(caster)) {
            totalHealing *= playerCombatHealingMultiplier;
        }
        pulseHealing = Math.min(caster.getMaxHealth() * 0.3, totalHealing) / 4.0;
        laterPulseMultiplier = 1.0;
        pulses = 1;
        caster.heal(pulseHealing);
        Bukkit.getPluginManager().registerEvents(this, Spellbook.getInstance().getImplementer());
        caster.getWorld().playSound(caster.getLocation(), Sound.ENTITY_PHANTOM_FLAP, 0.8f, 0.85f);
        // One puff where the caster vanished. Anything that stays with them would give them away.
        caster.getWorld().spawnParticle(Particle.LARGE_SMOKE, caster.getLocation().add(0, 1, 0), 14, 0.3, 0.6, 0.3, 0.02);
        return true;
    }

    @Override
    protected void onTick() {
        super.onTick();
        // New viewers and changed items bring the equipment back.
        if (active && currentTicks % 5 == 0) hideEquipment();
        if (currentTicks % 15 != 0 || pulses >= 4) return;
        pulses++;
        caster.heal(pulseHealing * laterPulseMultiplier);
        caster.getWorld().playSound(caster.getLocation(), Sound.BLOCK_SOUL_SAND_STEP, 0.3f, 1.5f);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() == caster && event.getFinalDamage() > 0) {
            laterPulseMultiplier = Math.max(0.35, laterPulseMultiplier * 0.6);
        }
    }

    @Override
    public double onAttack(LivingEntity target, double damage, PDamageType type) {
        currentTicks = keepAliveTicks;
        endCloak();
        return super.onAttack(target, damage, type);
    }

    /** Invisible creatures still show what they hold and wear. */
    private void hideEquipment() {
        Map<EquipmentSlot, ItemStack> nothing = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : VISIBLE_SLOTS) nothing.put(slot, ItemStack.empty());
        sendEquipment(nothing);
    }

    private void showEquipment() {
        if (caster.getEquipment() == null) return;
        Map<EquipmentSlot, ItemStack> worn = new EnumMap<>(EquipmentSlot.class);
        for (EquipmentSlot slot : VISIBLE_SLOTS) worn.put(slot, caster.getEquipment().getItem(slot));
        sendEquipment(worn);
    }

    private void sendEquipment(Map<EquipmentSlot, ItemStack> equipment) {
        for (Player viewer : caster.getTrackedBy()) {
            if (viewer != caster) viewer.sendEquipmentChange(caster, equipment);
        }
    }

    private void endCloak() {
        if (!active) return;
        active = false;
        showEquipment();
        ACTIVE_CLOAKS.remove(caster.getUniqueId(), this);
        caster.removePotionEffect(PotionEffectType.INVISIBILITY);
        if (previousInvisible != null && previousInvisible.getDuration() > currentTicks) {
            caster.addPotionEffect(previousInvisible.withDuration(previousInvisible.getDuration() - currentTicks));
        }
        if (previousGlowing != null && previousGlowing.getDuration() > currentTicks) {
            caster.addPotionEffect(previousGlowing.withDuration(previousGlowing.getDuration() - currentTicks));
        }
    }

    @Override
    protected void cleanup() {
        HandlerList.unregisterAll(this);
        endCloak();
        super.cleanup();
    }
}
