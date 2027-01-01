package de.erethon.hecate.listeners;

import com.destroystokyo.paper.event.entity.EntityAddToWorldEvent;
import com.destroystokyo.paper.event.entity.EntityRemoveFromWorldEvent;
import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.ui.EntityStatusDisplay;
import de.erethon.hecate.ui.EntityStatusDisplayManager;
import de.erethon.spellbook.api.SpellChannelFinishEvent;
import de.erethon.spellbook.api.SpellChannelStartEvent;
import de.erethon.spellbook.api.SpellEffect;
import de.erethon.spellbook.api.SpellEffectAddEvent;
import de.erethon.spellbook.api.SpellEffectRemoveEvent;
import de.erethon.spellbook.api.SpellTrait;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.teams.TeamManager;
import net.kyori.adventure.sound.Sound;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.entity.EntityRegainHealthEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.HashSet;
import java.util.Set;

public class EntityListener implements Listener {

    private static final int TEAM_CLEANUP_TICKS = 6000;
    private static final NamespacedKey MARKER_KEY = new NamespacedKey("erethon", "no_nametag");

    private final EntityStatusDisplayManager displayManager = Hecate.getInstance().getStatusDisplayManager();
    private final TeamManager teamManager = Hecate.getInstance().getSpellbook().getTeamManager();

    public EntityListener() {
        Bukkit.getScheduler().runTaskTimer(Hecate.getInstance(), teamManager::forgetGone, TEAM_CLEANUP_TICKS, TEAM_CLEANUP_TICKS);
    }

    private boolean isStatusDisplayExcluded(LivingEntity entity) {
        return entity instanceof ArmorStand
                || entity.getPersistentDataContainer().has(MARKER_KEY, PersistentDataType.BOOLEAN);
    }

    /** Fire, hunger and natural healing are made for 100 health, falls for the 20 of vanilla. They keep their share at every level. */
    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onEnvironmentalDamage(EntityDamageEvent event) {
        if (!(event instanceof EntityDamageByEntityEvent) && event.getEntity() instanceof Player player && isEnvironment(event.getCause())) {
            double factor = event.getCause() == EntityDamageEvent.DamageCause.FALL ? fallFactor(player.getMaxHealth()) : environmentFactor(player.getMaxHealth());
            event.setDamage(event.getDamage() * factor);
        }
    }

    @EventHandler(priority = EventPriority.LOWEST, ignoreCancelled = true)
    public void onNaturalHealing(EntityRegainHealthEvent event) {
        if (event.getEntity() instanceof Player player && event.getRegainReason() != EntityRegainHealthEvent.RegainReason.CUSTOM) {
            event.setAmount(event.getAmount() * environmentFactor(player.getMaxHealth()));
        }
    }

    static double fallFactor(double maxHealth) {
        return Math.max(1, maxHealth / 20);
    }

    static double environmentFactor(double maxHealth) {
        return Math.max(1, maxHealth / 100);
    }

    /** CUSTOM is damage that plugins decide on. KILL and SUICIDE already take everything. */
    static boolean isEnvironment(EntityDamageEvent.DamageCause cause) {
        return switch (cause) {
            case CUSTOM, KILL, SUICIDE, ENTITY_ATTACK, ENTITY_SWEEP_ATTACK, PROJECTILE, ENTITY_EXPLOSION, THORNS -> false;
            default -> true;
        };
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onDamage(EntityDamageEvent event) {
        if (event.getEntity() instanceof LivingEntity living) {
            EntityStatusDisplay display = displayManager.getStatusDisplay(living);
            if (display == null) {
                if (isStatusDisplayExcluded(living)) {
                    return;
                }
                display = new EntityStatusDisplay(living);
                displayManager.addStatusDisplay(living, display);
            }
            displayManager.queueHealthUpdate(display);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onHeal(EntityRegainHealthEvent event) {
        if (event.getAmount() <= 0) return; // Every creature without regeneration heals by nothing once a second
        EntityStatusDisplay display = displayManager.getStatusDisplay(event.getEntity());
        if (display != null) {
            displayManager.queueHealthUpdate(display);
        }
    }

    @EventHandler
    public void onEntityAdd(EntityAddToWorldEvent event) {
        if (event.getEntity() instanceof ArmorStand) {
            return;
        }
        if (event.getEntity() instanceof LivingEntity living) {
            teamManager.loadEntity(living);
        }
        if (displayManager.hasStatusDisplay(event.getEntity())) {
            return;
        }
        if (event.getEntity() instanceof LivingEntity living) {
            BukkitRunnable tickLater = new BukkitRunnable() {
                @Override
                public void run() {
                    if (isStatusDisplayExcluded(living)) {
                        return;
                    }
                    if (displayManager.hasStatusDisplay(living)) {
                        cancel();
                        return;
                    }
                    if (living.isDead() || !living.isValid()) {
                        cancel();
                        return;
                    }
                    displayManager.addStatusDisplay(living, new EntityStatusDisplay(living));
                    cancel();
                }
            };
            tickLater.runTaskLater(Hecate.getInstance(), 5);
        }
    }


    // We need to clear things in case someone logs out or is despawned while having a buff active
    @EventHandler
    public void onEntityRemove(EntityRemoveFromWorldEvent event) {
        if (event.getEntity() instanceof LivingEntity living) {
            living.getEffects().forEach(SpellEffect::onRemove);
            if (displayManager.hasStatusDisplay(living)) {
                displayManager.removeStatusDisplay(living);
            }
            var reason = ((CraftEntity) living).getHandle().getRemovalReason();
            // Unloaded creatures keep their team, as those that don't store it could not get it back
            if (!(living instanceof Player) && reason != null && reason.shouldDestroy()) {
                teamManager.markGone(living.getUniqueId());
            }
        }
    }

    @EventHandler
    public void onLogin(PlayerJoinEvent event) {
        event.getPlayer().displayName(Component.empty());
    }

    @EventHandler(ignoreCancelled = true)
    public void onDeath(EntityDeathEvent event) {
        if (displayManager.hasStatusDisplay(event.getEntity())) {
            displayManager.removeStatusDisplay(event.getEntity());
        }
    }

    @EventHandler
    public void onLogout(PlayerQuitEvent event) {
        event.getPlayer().getEffects().forEach(SpellEffect::onRemove);
        Set<SpellTrait> toRemove = new HashSet<>(event.getPlayer().getActiveTraits());
        toRemove.stream().map(SpellTrait::getData).forEach(event.getPlayer()::removeTrait);
    }

    @EventHandler
    public void onEffectAdd(SpellEffectAddEvent event) {
        LivingEntity entity = (LivingEntity) event.getTarget();
        if (isStatusDisplayExcluded(entity)) {
            return;
        }
        if (!displayManager.hasStatusDisplay(entity)) {
            displayManager.addStatusDisplay(entity, new EntityStatusDisplay(entity));
        }
        // The effect is only added after the event, and other listeners may still cancel it.
        Bukkit.getScheduler().runTask(Hecate.getInstance(), () -> {
            EntityStatusDisplay display = displayManager.getStatusDisplay(entity);
            if (display != null) {
                display.updateStatusDisplay();
            }
        });
    }

    @EventHandler
    public void onEffectRemove(SpellEffectRemoveEvent event) {
        LivingEntity entity = (LivingEntity) event.getTarget();
        if (isStatusDisplayExcluded(entity)) {
            return;
        }
        if (!displayManager.hasStatusDisplay(entity)) {
            displayManager.addStatusDisplay(entity, new EntityStatusDisplay(entity));
        }
        displayManager.getStatusDisplay(entity).updateStatusDisplay();
    }

    @EventHandler
    public void onChannelStart(SpellChannelStartEvent event) {
        LivingEntity entity = (LivingEntity) event.getCaster();
        if (isStatusDisplayExcluded(entity)) {
            return;
        }
        if (!displayManager.hasStatusDisplay(entity)) {
            displayManager.addStatusDisplay(entity, new EntityStatusDisplay(entity));
        }
        displayManager.getStatusDisplay(entity).updateStatusDisplay();
        SpellbookSpell spell = event.getSpell();
        int duration = spell.channelDuration;
        BukkitRunnable channelSound = new BukkitRunnable() {
            @Override
            public void run() {
                // Removed entities keep channeling forever
                if (!entity.isValid() || !entity.isChanneling()) {
                    cancel();
                    return;
                }
                float pitch = 1.5f - ((float) spell.currentChannelTicks / duration);
                entity.playSound(Sound.sound(org.bukkit.Sound.BLOCK_NOTE_BLOCK_PLING, Sound.Source.RECORD, 0.66f, pitch));
            }
        };
        if (spell.isMovementInterrupted) {
            channelSound.runTaskTimer(Hecate.getInstance(), 0, 7);
        }
        BukkitRunnable updateChannelProgress = new BukkitRunnable() {
            @Override
            public void run() {
                // Removed entities keep channeling forever
                if (!entity.isValid() || !entity.isChanneling()) {
                    cancel();
                    return;
                }
                if (displayManager.hasStatusDisplay(entity)) {
                    displayManager.getStatusDisplay(entity).updateChannelProgress(spell.currentChannelTicks, duration);
                }
            }
        };
        updateChannelProgress.runTaskTimer(Hecate.getInstance(), 0, 1);
    }

    @EventHandler
    public void onChannelFinish(SpellChannelFinishEvent event) {
        LivingEntity entity = (LivingEntity) event.getCaster();
        if (isStatusDisplayExcluded(entity)) {
            return;
        }
        if (!displayManager.hasStatusDisplay(entity)) {
            displayManager.addStatusDisplay(entity, new EntityStatusDisplay(entity));
        }
        displayManager.getStatusDisplay(entity).updateStatusDisplay();
        if (event.wasInterrupted()) {
            displayManager.getStatusDisplay(entity).showText(Component.translatable("hecate.combat.interrupted", "Interrupted!").color(NamedTextColor.RED), 60);
            entity.playSound(Sound.sound(org.bukkit.Sound.ENTITY_VILLAGER_NO, Sound.Source.RECORD, 1, 1));
        }
    }


}
