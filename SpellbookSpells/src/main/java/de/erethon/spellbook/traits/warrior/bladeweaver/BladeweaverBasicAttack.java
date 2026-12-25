package de.erethon.spellbook.traits.warrior.bladeweaver;

import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphStyle;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.TraitData;
import org.bukkit.NamespacedKey;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.bladeweaver.BladeStep;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.scheduler.BukkitRunnable;

/**
 * Each basic attack grants energy (ult charge) and temporary bonus health, which decays over time.
 * For a while after Blade Step the next attack becomes Blade Whirl.
 */
public class BladeweaverBasicAttack extends SpellTrait implements Listener {

    private final int energyPerAttack = data.getInt("energyPerAttack", 5);
    private final double bonusHealthPercentPerHit = data.getDouble("bonusHealthPercentPerHit", 1.0); // 1% per hit
    private final double maxBonusHealthPercent = data.getDouble("maxBonusHealthPercent", 10.0); // 10% max
    private final int bonusHealthDuration = data.getInt("bonusHealthDurationTicks", 100); // 5 seconds
    private final int bonusHealthDecayInterval = data.getInt("bonusHealthDecayIntervalTicks", 20); // Every second
    private final double bonusHealthDecayPercent = data.getDouble("bonusHealthDecayPercent", 1.0); // 1% per decay

    private static final NamespacedKey BONUS_HEALTH_KEY = NamespacedKey.fromString("spellbook:bladeweaver_bonus_health");

    private final int followUpTicks = data.getInt("followUpTicks", 60);
    private int followUpUntil;
    private Telegraph followUp;

    private double currentBonusHealth = 0;
    private double appliedBonusHealth = 0;
    private AttributeModifier currentModifier = null;
    private BukkitRunnable decayTask = null;

    public BladeweaverBasicAttack(TraitData data, LivingEntity caster) {
        super(data, caster);
    }

    public static BladeweaverBasicAttack of(LivingEntity caster) {
        for (SpellTrait trait : caster.getActiveTraits()) {
            if (trait instanceof BladeweaverBasicAttack attack) return attack;
        }
        return null;
    }

    /** Blade Step opens a short time in which other blades do more. */
    public void openFollowUp() {
        closeFollowUp();
        followUpUntil = Bukkit.getCurrentTick() + followUpTicks;
        followUp = Telegraph.circle(caster.getLocation(), 1.1).by(caster).style(TelegraphStyle.of(BladeStep.class)).aura()
                .follow(caster).lasting(followUpTicks).timer().show();
        SkillSound.playTo(caster, "bladeweaver/ready", 0.7f, 1f);
    }

    /** @return whether Blade Step was used shortly before. It only counts once. */
    public boolean useFollowUp() {
        boolean open = Bukkit.getCurrentTick() < followUpUntil;
        closeFollowUp();
        return open;
    }

    private void closeFollowUp() {
        followUpUntil = 0;
        if (followUp != null) followUp.close();
        followUp = null;
    }

    @EventHandler
    public void onSwing(PlayerInteractEvent event) {
        if (event.getPlayer() == caster && event.getAction().isLeftClick()) whirl();
    }

    @EventHandler(ignoreCancelled = true)
    public void onMelee(PrePlayerAttackEntityEvent event) {
        if (event.getPlayer() == caster && whirl()) event.setCancelled(true);
    }

    private boolean whirl() {
        if (Bukkit.getCurrentTick() >= followUpUntil
                || !caster.getPersistentDataContainer().has(Spellbook.PERSISTENT_CASTING_KEY)) return false;
        SpellData whirl = Bukkit.getServer().getSpellbookAPI().getLibrary().getSpellByID("BladeWhirl");
        if (whirl == null || !useFollowUp()) return false;
        whirl.queue(caster);
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onConfirmedWeaponHit(EntityDamageByEntityEvent event) {
        CombatSource source = event.getCombatSource();
        if (event.getDamager() != caster || !(event.getEntity() instanceof LivingEntity target)
                || source == null || source.type() != CombatSource.Type.BASIC_ATTACK
                || event.getFinalDamage() <= 0 || !Spellbook.canAttack(caster, target)) return;
        caster.addEnergy(energyPerAttack);
        double baseMaxHealth = getBaseMaxHealth();
        double bonusHealthAmount = baseMaxHealth * (bonusHealthPercentPerHit / 100.0);
        addBonusHealth(bonusHealthAmount);
    }

    /** Max health from level and gear, excluding this trait's temporary modifier. */
    private double getBaseMaxHealth() {
        return Math.max(1.0, caster.getAttribute(Attribute.MAX_HEALTH).getValue() - currentBonusHealth);
    }

    /**
     * Adds bonus health to the caster. Can be called from abilities too.
     */
    public void addBonusHealth(double amount) {
        double baseMaxHealth = getBaseMaxHealth();
        double maxBonus = baseMaxHealth * (maxBonusHealthPercent / 100.0);
        double newBonusHealth = Math.min(currentBonusHealth + amount, maxBonus);

        if (newBonusHealth != currentBonusHealth) {
            currentBonusHealth = newBonusHealth;
            updateHealthModifier();

            // Start or reset decay timer
            startDecayTimer();
        }
    }

    private void updateHealthModifier() {
        // Remove old modifier if exists
        if (currentModifier != null) {
            caster.getAttribute(Attribute.MAX_HEALTH).removeModifier(currentModifier);
        }

        if (currentBonusHealth > 0) {
            // Create new modifier with current bonus health
            currentModifier = new AttributeModifier(
                BONUS_HEALTH_KEY,
                currentBonusHealth,
                AttributeModifier.Operation.ADD_NUMBER
            );
            caster.getAttribute(Attribute.MAX_HEALTH).addTransientModifier(currentModifier);

            // Only the new temporary health is filled; refreshing never reheals old bonus health.
            double currentHealth = caster.getHealth();
            double maxHealth = caster.getAttribute(Attribute.MAX_HEALTH).getValue();
            caster.setHealth(Math.min(currentHealth + Math.max(0, currentBonusHealth - appliedBonusHealth), maxHealth));
        }
        appliedBonusHealth = currentBonusHealth;
    }

    private void startDecayTimer() {
        // Cancel existing decay task
        if (decayTask != null) {
            decayTask.cancel();
        }

        // Start new decay task
        decayTask = new BukkitRunnable() {
            private int ticksRemaining = bonusHealthDuration;

            @Override
            public void run() {
                ticksRemaining -= bonusHealthDecayInterval;

                if (ticksRemaining <= 0 || currentBonusHealth <= 0) {
                    // Remove all bonus health
                    removeBonusHealth();
                    this.cancel();
                    return;
                }

                // Decay bonus health by percentage
                double baseMaxHealth = getBaseMaxHealth();
                double decayAmount = baseMaxHealth * (bonusHealthDecayPercent / 100.0);
                currentBonusHealth = Math.max(0, currentBonusHealth - decayAmount);
                updateHealthModifier();

                if (currentBonusHealth <= 0) {
                    this.cancel();
                }
            }
        };
        decayTask.runTaskTimer(Spellbook.getInstance().getImplementer(), bonusHealthDecayInterval, bonusHealthDecayInterval);
    }

    private void removeBonusHealth() {
        if (currentModifier != null) {
            caster.getAttribute(Attribute.MAX_HEALTH).removeModifier(currentModifier);
            currentModifier = null;
        }
        currentBonusHealth = 0;
        appliedBonusHealth = 0;
    }

    @Override
    protected void onAdd() {
        super.onAdd();
        caster.setMaxEnergy(100);
        Bukkit.getPluginManager().registerEvents(this, Spellbook.getInstance().getImplementer());
    }

    @Override
    protected void onRemove() {
        HandlerList.unregisterAll(this);
        closeFollowUp();
        removeBonusHealth();
        if (decayTask != null) {
            decayTask.cancel();
            decayTask = null;
        }
        super.onRemove();
    }
}
