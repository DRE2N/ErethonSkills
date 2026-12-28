package de.erethon.spellbook.aoe.telegraph;

import com.destroystokyo.paper.event.player.PlayerPostRespawnEvent;
import de.erethon.spellbook.VisualSettings;
import org.bukkit.Bukkit;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Keeps the shown areas and tells each player about the ones they may see. */
public final class TelegraphManager implements Listener {

    private static final double RANGE = 48;
    private static final int DUST_INTERVAL = 4;

    private final List<Telegraph> telegraphs = new ArrayList<>();
    private final Map<UUID, TelegraphView> views = new HashMap<>();
    private final BukkitTask task;
    private int ticks;

    public TelegraphManager(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        task = Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 1, 1);
    }

    void add(Telegraph telegraph) {
        telegraphs.add(telegraph);
    }

    private void tick() {
        ticks++;
        if (telegraphs.isEmpty() && views.isEmpty()) {
            return;
        }
        telegraphs.removeIf(telegraph -> !telegraph.tick());
        for (Player player : Bukkit.getOnlinePlayers()) {
            VisualSettings settings = VisualSettings.of(player);
            update(player, settings, visibleTo(player, settings));
        }
    }

    private List<Telegraph> visibleTo(Player player, VisualSettings settings) {
        List<Telegraph> visible = new ArrayList<>();
        Location here = player.getLocation();
        for (Telegraph telegraph : telegraphs) {
            Location center = telegraph.center();
            double range = RANGE + telegraph.reach();
            if (center.getWorld() == here.getWorld() && center.distanceSquared(here) <= range * range
                    && telegraph.isVisibleTo(player) && (settings.alliedAreas() || !telegraph.isOfAlly(player))) {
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

    private static void drawDust(Player player, Telegraph telegraph, VisualSettings settings) {
        if (!telegraph.isRunning()) {
            return;
        }
        boolean faint = telegraph.isFaintFor(player);
        Particle.DustOptions dust = new Particle.DustOptions(Color.fromRGB(telegraph.primary(telegraph.isDangerTo(player), settings.warning())), faint ? 0.5f : 1);
        drawOutline(player, telegraph, 1, dust);
        double progress = telegraph.progress();
        if (progress < 1 && !faint) {
            drawOutline(player, telegraph, progress, dust);
        }
    }

    private static void drawOutline(Player player, Telegraph telegraph, double scale, Particle.DustOptions dust) {
        for (Vector point : telegraph.outline(scale)) {
            player.spawnParticle(Particle.DUST, onGround(telegraph.center().clone().add(point)), 1, 0.05, 0.05, 0.05, 0, dust);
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
