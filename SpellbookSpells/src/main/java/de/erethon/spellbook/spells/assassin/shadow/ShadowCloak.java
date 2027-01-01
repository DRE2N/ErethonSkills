package de.erethon.spellbook.spells.assassin.shadow;

import org.bukkit.util.Vector;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.papyrus.PDamageType;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.combat.HealingContext;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.utils.SpellListeners;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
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

/**
 * The caster vanishes, heals and runs faster, while an echo stays behind and draws the enemies. Attacking or
 * casting another skill ends it.
 * The effects expire even if the cleanup of the spell is interrupted.
 */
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
    private final double decoyRadius = data.getDouble("decoyRadius", 16);
    private final int speedLevel = data.getInt("speedLevel", 1);
    private LivingEcho decoy;

    public ShadowCloak(LivingEntity caster, SpellData spellData) {
        super(caster, spellData);
        keepAliveTicks = duration * 20;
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
        double totalHealing = Spellbook.byHealth(caster, baseHealing + healingPower * healingPowerCoefficient);
        if (HealingContext.isPlayerCombat(caster)) {
            totalHealing *= playerCombatHealingMultiplier;
        }
        pulseHealing = Math.min(caster.getMaxHealth() * 0.3, totalHealing) / 4.0;
        laterPulseMultiplier = 1.0;
        pulses = 1;
        caster.heal(pulseHealing);
        SpellListeners.register(this);
        caster.addPotionEffect(new PotionEffect(PotionEffectType.SPEED, keepAliveTicks, speedLevel, true, false, false));
        // One puff where the caster vanished. Anything that stays with them would give them away.
        SkillSound.play(caster.getLocation(), "shadow/cloak", 0.9f, 1f);
        SkillModel.pop(look, middle(caster), THEME, "shell", 0.5f, 3f, 9);
        SkillModel.ring(look, caster.getLocation().add(0, 0.2, 0), new Vector(0, 1, 0), THEME, 3.4f, 0.4f, 9);
        SkillModel.scatter(look, middle(caster), new Vector(0, 1, 0), THEME, "shard", 12, 2, 1, 0.7f, 14);
        leaveDecoy();
        return true;
    }

    private void leaveDecoy() {
        LivingEcho echo = LivingEcho.of(caster);
        if (echo == null) {
            echo = decoy = LivingEcho.summon(caster, caster.getLocation());
        } else {
            echo.moveTo(caster.getLocation());
        }
        LivingEntity body = echo.body();
        for (Mob mob : caster.getLocation().getNearbyEntitiesByType(Mob.class, decoyRadius)) {
            // Those who find the caster anyway may turn back at once.
            if (mob.getTarget() == caster) mob.setTarget(body);
        }
    }

    @Override
    protected void onTick() {
        super.onTick();
        // New viewers and changed items bring the equipment back.
        if (active && currentTicks % 5 == 0) hideEquipment();
        if (currentTicks % 15 != 0 || pulses >= 4) return;
        pulses++;
        caster.heal(pulseHealing * laterPulseMultiplier);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() == caster && event.getFinalDamage() > 0) {
            laterPulseMultiplier = Math.max(0.35, laterPulseMultiplier * 0.6);
        }
    }

    @Override
    public double onAttack(LivingEntity target, double damage, PDamageType type) {
        end();
        return super.onAttack(target, damage, type);
    }

    @Override
    protected boolean keepsCloak() {
        return true;
    }

    /** Ends the cloak of a caster, if they wear one. */
    public static void reveal(LivingEntity caster) {
        ShadowCloak cloak = ACTIVE_CLOAKS.get(caster.getUniqueId());
        if (cloak != null) cloak.end();
    }

    private void end() {
        endSpell();
        endCloak();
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
        if (decoy != null) decoy.vanish();
        PotionEffect speed = caster.getPotionEffect(PotionEffectType.SPEED);
        if (speed != null && speed.getAmplifier() == speedLevel && speed.getDuration() <= keepAliveTicks) {
            caster.removePotionEffect(PotionEffectType.SPEED);
        }
        caster.removePotionEffect(PotionEffectType.INVISIBILITY);
        if (previousInvisible != null && previousInvisible.getDuration() > currentTicks) {
            caster.addPotionEffect(previousInvisible.withDuration(previousInvisible.getDuration() - currentTicks));
        }
        if (previousGlowing != null && previousGlowing.getDuration() > currentTicks) {
            caster.addPotionEffect(previousGlowing.withDuration(previousGlowing.getDuration() - currentTicks));
        }
        if (caster.isValid()) {
            SkillModel.pop(look, middle(caster), THEME, "shell", 2.6f, 0.2f, 7);
            SkillModel.scatter(look, middle(caster), null, THEME, "shard", 8, 1.6, 1, 0.5f, 10);
            SkillSound.play(caster, "shadow/fade", 0.7f, 1.2f);
        }
    }

    @Override
    protected void cleanup() {
        SpellListeners.unregister(this);
        endCloak();
        super.cleanup();
    }
}
