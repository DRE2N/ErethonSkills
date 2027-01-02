package de.erethon.spellbook.traits.warrior.bladeweaver;

import de.erethon.papyrus.PDamageType;
import de.erethon.papyrus.combat.CombatSource;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.aoe.telegraph.Telegraph;
import de.erethon.spellbook.aoe.telegraph.TelegraphStyle;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.api.TraitData;
import de.erethon.spellbook.combat.Impact;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.warrior.bladeweaver.BladeweaverBaseSpell;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import de.erethon.spellbook.spells.vfx.SkillSound;
import de.erethon.spellbook.spells.warrior.bladeweaver.BladeStep;
import de.erethon.spellbook.utils.SpellListeners;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import org.bukkit.Bukkit;
import org.bukkit.attribute.Attribute;
import org.bukkit.attribute.AttributeModifier;
import org.bukkit.entity.LivingEntity;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.bukkit.util.Vector;

/**
 * Each basic attack grants temporary bonus health, which decays over time. Energy only comes from abilities.
 * Right after any other skill the next hit is a burning one, which cuts deeper and gives far more bonus health. So skills and
 * attacks want to take turns. For a while after Blade Step the next attack becomes Blade Whirl.
 */
public class BladeweaverBasicAttack extends SpellTrait implements Listener {

    private final double bonusHealthPercentPerHit = data.getDouble("bonusHealthPercentPerHit", 1.5); // 1.5% per hit
    private final double maxBonusHealthPercent = data.getDouble("maxBonusHealthPercent", 10.0); // 10% max
    private final int bonusHealthDuration = data.getInt("bonusHealthDurationTicks", 100); // 5 seconds
    private final int bonusHealthDecayInterval = data.getInt("bonusHealthDecayIntervalTicks", 20); // Every second
    private final double bonusHealthDecayPercent = data.getDouble("bonusHealthDecayPercent", 1.0); // 1% per decay

    private static final NamespacedKey BONUS_HEALTH_KEY = NamespacedKey.fromString("spellbook:bladeweaver_bonus_health");

    private final int surgeTicks = data.getInt("surgeTicks", 40);
    private final double surgeFactor = data.getDouble("surgeFactor", 1.2);
    private final double surgeHealth = data.getDouble("surgeHealth", 3);
    private int surgeUntil;
    private boolean surging;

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

    @Override
    protected SpellbookSpell onSpellCast(SpellbookSpell casted) {
        if (casted instanceof BladeweaverBaseSpell && !(casted instanceof BladeStep)) surgeUntil = Bukkit.getCurrentTick() + surgeTicks;
        return super.onSpellCast(casted);
    }

    @Override
    public double onAttack(LivingEntity target, double damage, PDamageType type) {
        surging = Bukkit.getCurrentTick() < surgeUntil && Spellbook.canAttack(caster, target);
        return super.onAttack(target, damage, type) * (surging ? surgeFactor : 1);
    }

    /** The burning hit after a skill. */
    private void surge(LivingEntity target) {
        surging = false;
        surgeUntil = 0;
        SkillLook look = SkillLook.of(caster, BladeStep.class);
        Location at = target.getLocation().add(0, target.getHeight() * 0.55, 0);
        Vector way = at.toVector().subtract(caster.getEyeLocation().toVector());
        String theme = BladeweaverBaseSpell.theme(caster);
        // A single slanted cut that burns on the body.
        SkillModel.cut(look, at, way, theme, "slash", 2.6f * (float) Math.clamp(target.getWidth() / 0.6, 0.9, 2), 0.75f, 5);
        SkillModel.scatter(look, at, way, theme, "shard", 5, 1.6, 0.6, 0.5f, 7);
        SkillSound.play(target, "bladeweaver/hit", 0.9f, 0.85f);
        // After the damage, which the event comes before.
        Bukkit.getScheduler().runTask(Spellbook.getInstance().getImplementer(), () -> {
            if (caster.isValid() && target.getWorld() == caster.getWorld()) Impact.MEDIUM.land(caster, target, way, null);
        });
    }

    /** Blade Step opens a short time in which other blades do more. */
    public void openFollowUp() {
        closeFollowUp();
        followUpUntil = Bukkit.getCurrentTick() + followUpTicks;
        followUp = BladeweaverBaseSpell.paint(Telegraph.circle(caster.getLocation(), 1.1), caster).by(caster).style(TelegraphStyle.of(BladeStep.class)).aura()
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
        double baseMaxHealth = getBaseMaxHealth();
        double bonusHealthAmount = baseMaxHealth * (bonusHealthPercentPerHit / 100.0) * (surging ? surgeHealth : 1);
        addBonusHealth(bonusHealthAmount);
        if (surging) surge(target);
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
        SpellListeners.register(this);
    }

    @Override
    protected void onRemove() {
        SpellListeners.unregister(this);
        closeFollowUp();
        removeBonusHealth();
        if (decayTask != null) {
            decayTask.cancel();
            decayTask = null;
        }
        super.onRemove();
    }
}
