package de.erethon.spellbook.spells.vfx;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.VisualSettings;
import net.minecraft.network.protocol.BundlerInfo;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Display;
import net.minecraft.world.phys.Vec3;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerChangedWorldEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.event.player.PlayerRespawnEvent;
import org.bukkit.event.server.PluginDisableEvent;
import org.bukkit.plugin.Plugin;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.logging.Level;

/**
 * The displays of skills, which only exist for the players who see them. No world holds them, so they cost no
 * entity, no tracking and no task of their own: one pass at the end of every tick runs what is due, sends what is new
 * or changed and takes away what is over.
 */
public final class SkillDisplays implements Listener {

    /** Displays that stay look for their viewers again this often, for those who walk up or away. */
    private static final int LOOK_AGAIN_TICKS = 20;
    /** The same for what disappears for those who walk into it. */
    private static final int LOOK_INSIDE_TICKS = 4;
    /** How much farther than the range somebody may be before a display is taken from them again. */
    private static final double LEAVE_MARGIN = 8;
    /** What is meant for a single player may show them something far away. */
    private static final double GUIDE_RANGE = 200;

    /** Something that moves its displays every tick until it cancels itself. */
    abstract static class Scene implements Runnable {
        private boolean over;

        protected final void cancel() {
            over = true;
        }
    }

    static final class Viewer {
        private final Player player;
        private final DisplayBudget budget = new DisplayBudget();
        private final List<Packet<? super ClientGamePacketListener>> packets = new ArrayList<>();
        private int[] gone = new int[16];
        private int goneCount;
        private boolean waiting;
        private int mark;
        /** The last answers about a caster. One effect asks the same for each of its pieces. */
        private LivingEntity askedCaster;
        private boolean askedAlly;
        private boolean askedSeen;
        private int askedTick = -1;

        private Viewer(Player player) {
            this.player = player;
        }
    }

    private final Plugin plugin;
    private final boolean packetOnly;
    private final double range;
    private final DisplayBudget.Limits limits;

    private final List<PacketDisplay> live = new ArrayList<>();
    private final Map<Integer, List<Runnable>> due = new HashMap<>();
    private final List<Scene> scenes = new ArrayList<>();
    private final List<Scene> newScenes = new ArrayList<>();
    private final Map<UUID, Viewer> viewers = new HashMap<>();
    /** Where the players of a world are in this pass. */
    private final Map<World, ViewerGrid<Viewer>> grids = new IdentityHashMap<>();
    private final List<Viewer> waiting = new ArrayList<>();
    private final List<PacketDisplay> newDecoration = new ArrayList<>();
    private int tick;
    private int marks;

    public SkillDisplays(Plugin plugin) {
        this.plugin = plugin;
        YamlConfiguration config = YamlConfiguration.loadConfiguration(new File("spellbook.yml"));
        packetOnly = config.getBoolean("vfx.packetOnly", true);
        range = Math.max(8, config.getDouble("vfx.range", 64));
        limits = new DisplayBudget.Limits(Math.max(1, config.getInt("vfx.maxPerViewer", 512)),
                Math.max(1, config.getInt("vfx.maxNewPerViewerAndTick", 64)));
        if (!packetOnly) {
            plugin.getLogger().info("[Spellbook] vfx.packetOnly is off: skill displays are real entities.");
        }
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    /* For the classes that build displays */

    /** @param setup gives the display its look before anybody is told about it */
    static ItemDisplay spawn(SkillLook look, Location at, Consumer<ItemDisplay> setup) {
        SkillDisplays displays = Spellbook.getInstance().getSkillDisplays();
        if (!displays.packetOnly) {
            return at.getWorld().spawn(at, ItemDisplay.class, display -> {
                setup.accept(display);
                look.apply(display, at);
            });
        }
        PacketDisplay display = new PacketDisplay(look, at);
        setup.accept(display);
        displays.live.add(display);
        return display;
    }

    /** Runs something at the end of a later tick, after what the displays got in this one was sent. */
    static void later(int ticks, Runnable action) {
        if (ticks <= 0) {
            action.run();
            return;
        }
        SkillDisplays displays = Spellbook.getInstance().getSkillDisplays();
        displays.due.computeIfAbsent(displays.tick + ticks, at -> new ArrayList<>()).add(action);
    }

    /** Runs a scene at the end of every tick from the next one on. */
    static void play(Scene scene) {
        Spellbook.getInstance().getSkillDisplays().newScenes.add(scene);
    }

    /* The pass */

    @EventHandler
    public void onTickEnd(ServerTickEndEvent event) {
        List<Runnable> actions = due.remove(tick);
        if (actions != null) actions.forEach(this::run);
        for (int i = scenes.size() - 1; i >= 0; i--) {
            Scene scene = scenes.get(i);
            run(scene);
            if (scene.over) scenes.remove(i);
        }
        // New scenes wait a tick, so that the client knows their displays before they move.
        scenes.addAll(newScenes);
        newScenes.clear();
        if (!live.isEmpty()) {
            grids.clear();
            for (int i = 0; i < live.size(); i++) {
                PacketDisplay display = live.get(i);
                if (!display.removed) {
                    update(display);
                    continue;
                }
                takeFromAll(display);
                live.set(i, live.getLast());
                live.removeLast();
                i--;
            }
            // Decoration comes last, so that it only gets what the rest of this tick left over.
            newDecoration.forEach(this::addViewers);
            newDecoration.clear();
            send();
        }
        tick++;
    }

    private void run(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            // The other displays still need their turn
            plugin.getLogger().log(Level.WARNING, "[Spellbook] A skill display could not be updated", e);
        }
    }

    private void update(PacketDisplay display) {
        Display.ItemDisplay entity = display.getHandle();
        if (!display.announced) {
            display.announced = true;
            display.born = tick;
            // Whoever sees it gets all of it at once
            entity.getEntityData().packDirty();
            remember(display, entity);
            if (display.decoration) {
                newDecoration.add(display);
            } else {
                addViewers(display);
            }
            return;
        }
        List<SynchedEntityData.DataValue<?>> changed = entity.getEntityData().packDirty();
        boolean moved = entity.getX() != display.sentX || entity.getY() != display.sentY || entity.getZ() != display.sentZ
                || entity.getYRot() != display.sentYaw || entity.getXRot() != display.sentPitch;
        if (moved) remember(display, entity);
        if (!display.viewers.isEmpty()) {
            if (moved) sendToViewers(display, ClientboundEntityPositionSyncPacket.of(entity));
            if (changed != null) sendToViewers(display, new ClientboundSetEntityDataPacket(entity.getId(), changed));
        }
        if ((tick - display.born) % (display.hiddenWithin > 0 ? LOOK_INSIDE_TICKS : LOOK_AGAIN_TICKS) == 0) lookAgain(display);
    }

    private void sendToViewers(PacketDisplay display, Packet<? super ClientGamePacketListener> packet) {
        for (Viewer viewer : display.viewers) queue(viewer, packet);
    }

    private static void remember(PacketDisplay display, Display.ItemDisplay entity) {
        display.sentX = entity.getX();
        display.sentY = entity.getY();
        display.sentZ = entity.getZ();
        display.sentYaw = entity.getYRot();
        display.sentPitch = entity.getXRot();
    }

    private void addViewers(PacketDisplay display) {
        Display.ItemDisplay entity = display.getHandle();
        double x = entity.getX(), y = entity.getY(), z = entity.getZ();
        int known = ++marks;
        for (Viewer viewer : display.viewers) viewer.mark = known;
        Packet<? super ClientGamePacketListener> spawn = null;
        Packet<? super ClientGamePacketListener> data = null;
        for (Viewer viewer : display.only == null ? near(display.getWorld(), x, z) : onlyViewer(display)) {
            if (viewer.mark == known || !isWithin(viewer, x, y, z, range(display)) || !shows(display, viewer)
                    || !viewer.budget.admit(limits, DisplayBudget.Rank.of(isAllied(display, viewer), display.decoration))) {
                continue;
            }
            if (spawn == null) {
                spawn = new ClientboundAddEntityPacket(entity.getId(), entity.getUUID(), x, y, z, entity.getXRot(),
                        entity.getYRot(), entity.getType(), 0, Vec3.ZERO, entity.getYHeadRot());
                List<SynchedEntityData.DataValue<?>> values = entity.getEntityData().getNonDefaultValues();
                if (values != null) data = new ClientboundSetEntityDataPacket(entity.getId(), values);
            }
            queue(viewer, spawn);
            if (data != null) queue(viewer, data);
            display.viewers.add(viewer);
        }
    }

    private void lookAgain(PacketDisplay display) {
        Display.ItemDisplay entity = display.getHandle();
        World world = display.getWorld();
        for (int i = display.viewers.size() - 1; i >= 0; i--) {
            Viewer viewer = display.viewers.get(i);
            if (viewer.player.getWorld() != world || !shows(display, viewer)
                    || !isWithin(viewer, entity.getX(), entity.getY(), entity.getZ(), range(display) + LEAVE_MARGIN)) {
                display.viewers.remove(i);
                take(entity.getId(), viewer);
            }
        }
        addViewers(display);
    }

    private double range(PacketDisplay display) {
        return display.only == null ? range : Math.max(range, GUIDE_RANGE);
    }

    private List<Viewer> onlyViewer(PacketDisplay display) {
        Player player = display.only;
        if (!player.isOnline() || player.getWorld() != display.getWorld()) return List.of();
        return List.of(viewers.computeIfAbsent(player.getUniqueId(), id -> new Viewer(player)));
    }

    /** The players of a world are sorted once per pass, not for every display. */
    private List<Viewer> near(World world, double x, double z) {
        ViewerGrid<Viewer> grid = grids.get(world);
        if (grid == null) {
            grid = new ViewerGrid<>(range);
            for (Player player : world.getPlayers()) {
                grid.add(viewers.computeIfAbsent(player.getUniqueId(), id -> new Viewer(player)), player.getX(), player.getZ());
            }
            grids.put(world, grid);
        }
        return grid.near(x, z);
    }

    private static boolean isWithin(Viewer viewer, double x, double y, double z, double range) {
        Player player = viewer.player;
        double dx = player.getX() - x, dy = player.getY() - y, dz = player.getZ() - z;
        return dx * dx + dy * dy + dz * dz <= range * range;
    }

    /** Which variant this viewer gets: the display or nothing. */
    private boolean shows(PacketDisplay display, Viewer viewer) {
        Player player = viewer.player;
        if (display.only != null) return display.only == player;
        if (display.except == player) return false;
        if (display.hiddenWithin > 0 && isWithin(viewer, display.sentX, display.sentY, display.sentZ, display.hiddenWithin)) return false;
        if (display.decoration && !VisualSettings.isUnchanged() && !VisualSettings.of(player).extras()) return false;
        SkillLook look = display.look;
        if (look.packOnly() && PlainParticles.wantedBy(player)) return false;
        if (look.caster() == null || look.caster() == player) return true;
        if (viewer.askedTick != tick || viewer.askedCaster != look.caster()) {
            viewer.askedTick = tick;
            viewer.askedCaster = look.caster();
            viewer.askedAlly = Spellbook.isAlly(look.caster(), player);
            // Whoever is in another instance does not see the caster, and nothing of what they do either.
            viewer.askedSeen = Hidden.seesSkillsOf(look.caster(), player);
        }
        return viewer.askedSeen && (look.forAllies() || !viewer.askedAlly);
    }

    /** Only right after {@link #shows}, which asked for the caster of this display. */
    private boolean isAllied(PacketDisplay display, Viewer viewer) {
        LivingEntity caster = display.look.caster();
        return caster != null && caster != viewer.player && display.only == null && viewer.askedCaster == caster && viewer.askedAlly;
    }

    private void takeFromAll(PacketDisplay display) {
        int id = display.getHandle().getId();
        for (Viewer viewer : display.viewers) take(id, viewer);
        display.viewers.clear();
    }

    private void take(int id, Viewer viewer) {
        if (viewer.goneCount == viewer.gone.length) viewer.gone = Arrays.copyOf(viewer.gone, viewer.goneCount * 2);
        viewer.gone[viewer.goneCount++] = id;
        viewer.budget.release();
        wake(viewer);
    }

    private void queue(Viewer viewer, Packet<? super ClientGamePacketListener> packet) {
        viewer.packets.add(packet);
        wake(viewer);
    }

    private void wake(Viewer viewer) {
        if (viewer.waiting) return;
        viewer.waiting = true;
        waiting.add(viewer);
    }

    /** Everything a viewer gets in one tick arrives together, so that a display never shows before its look. */
    private void send() {
        for (Viewer viewer : waiting) {
            viewer.waiting = false;
            viewer.budget.nextTick();
            List<Packet<? super ClientGamePacketListener>> packets = viewer.packets;
            if (viewer.goneCount > 0) {
                packets.add(new ClientboundRemoveEntitiesPacket(Arrays.copyOf(viewer.gone, viewer.goneCount)));
                viewer.goneCount = 0;
            }
            ServerGamePacketListenerImpl connection = ((CraftPlayer) viewer.player).getHandle().connection;
            if (connection != null) {
                for (int from = 0; from < packets.size(); from += BundlerInfo.BUNDLE_SIZE_LIMIT) {
                    int to = Math.min(packets.size(), from + BundlerInfo.BUNDLE_SIZE_LIMIT);
                    // The network writes it later, so it gets a list of its own
                    connection.send(to - from == 1 ? packets.get(from) : new ClientboundBundlePacket(List.copyOf(packets.subList(from, to))));
                }
            }
            packets.clear();
        }
        waiting.clear();
    }

    /* Viewers and casters who go */

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        removeFrom(event.getPlayer());
        forget(viewers.remove(event.getPlayer().getUniqueId()));
    }

    @EventHandler
    public void onWorldChange(PlayerChangedWorldEvent event) {
        removeFrom(event.getPlayer());
        forget(viewers.get(event.getPlayer().getUniqueId()));
    }

    @EventHandler
    public void onRespawn(PlayerRespawnEvent event) {
        // The client starts over with an empty world. What still stands finds this player again when it looks.
        forget(viewers.get(event.getPlayer().getUniqueId()));
    }

    @EventHandler
    public void onDisable(PluginDisableEvent event) {
        if (event.getPlugin() != plugin) return;
        live.forEach(this::takeFromAll);
        live.clear();
        send();
    }

    /** Their skills end with them. What is left of those would stay with the others for good. */
    private void removeFrom(Player caster) {
        for (PacketDisplay display : live) {
            if (display.look.caster() == caster) display.remove();
        }
    }

    /** The client of this viewer already dropped what it was shown. */
    private void forget(Viewer viewer) {
        if (viewer == null) return;
        for (PacketDisplay display : live) display.viewers.remove(viewer);
        viewer.budget.clear();
    }
}
