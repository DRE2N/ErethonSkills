package de.erethon.hecate.ui;

import de.erethon.hecate.Hecate;
import org.bukkit.Bukkit;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class EntityStatusDisplayManager implements org.bukkit.event.Listener {
    private final Set<EntityStatusDisplay> trackingChanges = new HashSet<>();

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
    public void track(io.papermc.paper.event.player.PlayerTrackEntityEvent event) {
        var display = displays.get(event.getEntity());
        if (display != null) trackingChanges.add(display);
    }

    @org.bukkit.event.EventHandler
    public void untrack(io.papermc.paper.event.player.PlayerUntrackEntityEvent event) {
        var display = displays.get(event.getEntity());
        if (display != null) display.untrack(event.getPlayer());
    }

    // The client drops all entities on a respawn. Nothing untracks the plates of models, their holder is hidden.
    @org.bukkit.event.EventHandler
    public void onRespawn(com.destroystokyo.paper.event.player.PlayerPostRespawnEvent event) {
        for (EntityStatusDisplay display : displays.values()) {
            if (display.detached()) display.untrack(event.getPlayer());
        }
    }

    // Paper has already sent vanilla pairing and passenger packets for this tick.
    @org.bukkit.event.EventHandler
    public void flush(com.destroystokyo.paper.event.server.ServerTickEndEvent event) {
        trackingChanges.forEach(EntityStatusDisplay::syncViewers);
        trackingChanges.clear();
    }


    private final HashMap<Entity, EntityStatusDisplay> displays = new HashMap<>();
    private static final int REFRESH_PERIOD = 20;
    /** Every how many periods the name is checked, for changes by plugins that don't tell us. */
    private static final int NAME_PERIODS = 60;
    private final java.util.List<Set<EntityStatusDisplay>> refreshBuckets =
            java.util.stream.IntStream.range(0, REFRESH_PERIOD)
                    .<Set<EntityStatusDisplay>>mapToObj(i -> new HashSet<>()).toList();

    private Set<EntityStatusDisplay> bucket(Entity entity) {
        return refreshBuckets.get(Math.floorMod(entity.getEntityId(), REFRESH_PERIOD));
    }

    private final Set<EntityStatusDisplay> tickingStatusDisplays = new HashSet<>();
    private final Set<EntityStatusDisplay> pendingHealthUpdates = new HashSet<>();
    public static NamespacedKey ENTITY_STATUS_KEY = new NamespacedKey("spellbook", "status");

    public EntityStatusDisplayManager() {
        Bukkit.getPluginManager().registerEvents(this, Hecate.getInstance());
        BukkitRunnable tickDisplays = new BukkitRunnable() {
            private int nextBucket;
            private int period;

            @Override
            public void run() {
                var bucket = refreshBuckets.get(nextBucket);
                List<EntityStatusDisplay> withEffects = new ArrayList<>();
                for (EntityStatusDisplay display : bucket) {
                    display.updateLayout();
                    display.updateHealthDisplay();
                    if (display.holder.getEntityId() / REFRESH_PERIOD % NAME_PERIODS == period) display.updateDisplayName();
                    if (tickingStatusDisplays.contains(display)) withEffects.add(display);
                }
                withEffects.forEach(EntityStatusDisplay::onTick); // These can leave the bucket
                nextBucket = (nextBucket + 1) % REFRESH_PERIOD;
                if (nextBucket == 0) period = (period + 1) % NAME_PERIODS;
            }
        };
        tickDisplays.runTaskTimer(Hecate.getInstance(), 0, 1);
    }

    public boolean hasStatusDisplay(Entity entity) {
        return displays.containsKey(entity);
    }

    public void addStatusDisplay(Entity entity, EntityStatusDisplay display) {
        var old = displays.put(entity, display);
        var bucket = bucket(entity);
        if (old != null && old != display) {
            bucket.remove(old);
            trackingChanges.remove(old);
            pendingHealthUpdates.remove(old);
            old.remove();
        }
        bucket.add(display);
        trackingChanges.add(display);
    }

    public void queueHealthUpdate(EntityStatusDisplay display) {
        if (pendingHealthUpdates.add(display) && pendingHealthUpdates.size() == 1) {
            Bukkit.getScheduler().runTask(Hecate.getInstance(), () -> {
                pendingHealthUpdates.forEach(EntityStatusDisplay::updateHealthDisplay);
                pendingHealthUpdates.clear();
            });
        }
    }

    public void refreshPackText(Player viewer) {
        displays.values().forEach(display -> display.refresh(viewer));
    }

    public void markForTicking(EntityStatusDisplay display) {
        tickingStatusDisplays.add(display);
    }

    public void unmarkForTicking(EntityStatusDisplay display) {
        tickingStatusDisplays.remove(display);
    }

    public void removeStatusDisplay(Entity entity) {
        var display = displays.remove(entity);
        if (display != null) {
            bucket(entity).remove(display);
            trackingChanges.remove(display);
            pendingHealthUpdates.remove(display);
            display.remove();
        }
    }

    public void close() {
        displays.values().forEach(EntityStatusDisplay::remove);
        displays.clear();
        refreshBuckets.forEach(Set::clear);
        pendingHealthUpdates.clear();
        trackingChanges.clear();
    }

    public EntityStatusDisplay getStatusDisplay(Entity entity) {
        return displays.get(entity);
    }

}
