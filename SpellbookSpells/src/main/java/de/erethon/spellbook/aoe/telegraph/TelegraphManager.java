package de.erethon.spellbook.aoe.telegraph;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import de.erethon.spellbook.VisualSettings;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

/** Keeps the shown areas and tells each player about the ones they may see. */
public final class TelegraphManager implements Listener {

    private static final double RANGE = 48;
    private static final int DUST_INTERVAL = 4;

    private final List<Telegraph> telegraphs = new ArrayList<>();
    private final Map<UUID, TelegraphView> views = new HashMap<>();
    private final TelegraphZones zones = new TelegraphZones();
    /** The points on the ground, the same for everyone who sees an area with particles in this tick. */
    private final Map<Telegraph, Outline> outlines = new IdentityHashMap<>();
    private final BukkitTask task;
    private int ticks;

    public TelegraphManager(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
    }

    /** @param charge how far the area has filled up, or null when it has no charge or is full */
    private record Outline(List<Location> edge, @Nullable List<Location> charge) { }

    void add(Telegraph telegraph) {
        telegraphs.add(telegraph);
    }

    /**
     * Shuts a player into a zone. They only see the areas inside of it, no matter whose they are, and nobody else sees
     * those unless they are in a zone that contains them as well. Replaces the zone the player was in before.
     * <p>
     * It lasts until the player is released, dies, leaves the server or the world, or until its owner is gone.
     *
     * @param owner creature that is responsible for it, in the same world
     * @param zone  asked with the place of an area, often and for everyone around, so it should be cheap
     */
    public void isolate(@NotNull Player player, @NotNull Entity owner, @NotNull Predicate<Location> zone) {
        zones.isolate(player.getUniqueId(), owner, zone);
    }

    public void release(@NotNull Player player) {
        zones.release(player.getUniqueId());
    }

    /** Whether a player sees an area below their feet that is about to hit them. */
    public boolean isThreatened(@NotNull Player player) {
        return telegraphs.stream().anyMatch(telegraph -> telegraph.threatens(player) && telegraph.isVisibleTo(player)
                && (zones.isEmpty() || zones.isVisibleTo(player.getUniqueId(), telegraph.origin())));
    }

    /** Releases everyone this creature has isolated. */
    public void releaseAll(@NotNull Entity owner) {
        zones.releaseAll(owner);
    }

    private void tick() {
        ticks++;
        zones.releaseIf(TelegraphManager::isOver);
        if (telegraphs.isEmpty() && views.isEmpty()) {
            return;
        }
        telegraphs.removeIf(telegraph -> !telegraph.tick());
        outlines.clear();
        for (Player player : Bukkit.getOnlinePlayers()) {
            VisualSettings settings = VisualSettings.of(player);
            update(player, settings, visibleTo(player, settings));
        }
    }

    private static boolean isOver(UUID id, Entity owner) {
        Player player = Bukkit.getPlayer(id);
        return player == null || player.isDead() || !owner.isValid() || owner.getWorld() != player.getWorld();
    }

    private List<Telegraph> visibleTo(Player player, VisualSettings settings) {
        List<Telegraph> visible = new ArrayList<>();
        Location here = player.getLocation();
        for (Telegraph telegraph : telegraphs) {
            Location center = telegraph.center();
            double range = RANGE + telegraph.reach();
            if (center.getWorld() == here.getWorld() && center.distanceSquared(here) <= range * range
                    && telegraph.isVisibleTo(player) && (settings.alliedAreas() || !telegraph.isOfAlly(player))
                    && (zones.isEmpty() || zones.isVisibleTo(player.getUniqueId(), telegraph.origin()))) {
                visible.add(telegraph);
            }
        }
        return visible;
    }

    private void update(Player player, VisualSettings settings, List<Telegraph> visible) {
        TelegraphView view = views.get(player.getUniqueId());
        if (view != null && !view.settings().equals(settings)) {
            view.hide();
            views.remove(player.getUniqueId());
            view = null;
        }
        if (!TelegraphView.isSupported(player, settings)) {
            if (view != null) {
                view.hide();
                views.remove(player.getUniqueId());
            }
            if (ticks % DUST_INTERVAL == 0) {
                visible.forEach(telegraph -> drawDust(player, telegraph, settings));
            }
            return;
        }
        if (view == null && !visible.isEmpty()) {
            view = new TelegraphView(player, settings);
            views.put(player.getUniqueId(), view);
        }
        if (view != null && !view.update(visible)) {
            views.remove(player.getUniqueId());
        }
    }

    private void drawDust(Player player, Telegraph telegraph, VisualSettings settings) {
        if (!telegraph.isRunning()) {
            return;
        }
        boolean faint = telegraph.isFaintFor(player);
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(telegraph.primary(telegraph.isDangerTo(player), settings.warning())), faint ? 0.5f : 1);
        Outline outline = outlines.computeIfAbsent(telegraph, shown -> {
            double progress = shown.progress();
            return new Outline(points(shown, 1), progress < 1 ? points(shown, progress) : null);
        });
        draw(player, outline.edge(), dust);
        if (outline.charge() != null && !faint) {
            draw(player, outline.charge(), dust);
        }
    }

    private static List<Location> points(Telegraph telegraph, double scale) {
        Vector[] outline = telegraph.outline(scale);
        List<Location> points = new ArrayList<>(outline.length);
        for (Vector point : outline) {
            points.add(onGround(telegraph.center().clone().add(point)));
        }
        return points;
    }

    private static void draw(Player player, List<Location> points, Particle.DustOptions dust) {
        for (Location point : points) {
            player.spawnParticle(Particle.DUST, point, 1, 0.05, 0.05, 0.05, 0, dust);
        }
    }

    /** Follows the terrain for up to two blocks in both directions. */
    private static Location onGround(Location location) {
        for (int offset : new int[]{0, -1, -2, 1, 2}) {
            Location probe = location.clone().add(0, offset, 0);
            if (probe.getBlock().isSolid() && !probe.clone().add(0, 1, 0).getBlock().isSolid()) {
                probe.setY(probe.getBlock().getBoundingBox().getMaxY() + 0.1);
                return probe;
            }
        }
        return location.add(0, 0.1, 0);
    }

    /** The client compiles the effect when it first sees it, which takes seconds. Better on the loading screen than in a fight. */
    @EventHandler(priority = EventPriority.MONITOR)
    private void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        VisualSettings settings = VisualSettings.of(player);
        if (TelegraphView.isSupported(player, settings)) {
            TelegraphView view = new TelegraphView(player, settings);
            view.prepare();
            views.put(player.getUniqueId(), view);
        }
    }

    @EventHandler
    private void onQuit(PlayerQuitEvent event) {
        VisualSettings.forget(event.getPlayer().getUniqueId());
        views.remove(event.getPlayer().getUniqueId());
        release(event.getPlayer());
    }

    /** The client forgets all entities when it respawns. */
    @EventHandler
    private void onRespawn(PlayerPostRespawnEvent event) {
        TelegraphView view = views.get(event.getPlayer().getUniqueId());
        if (view != null) {
            view.forget();
        }
    }

    public void shutdown() {
        task.cancel();
        views.values().forEach(TelegraphView::hide);
        views.clear();
        telegraphs.clear();
    }
}
