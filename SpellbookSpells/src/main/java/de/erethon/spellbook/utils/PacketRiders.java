package de.erethon.spellbook.utils;

import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import io.netty.buffer.Unpooled;
import io.papermc.paper.event.player.PlayerTrackEntityEvent;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import org.bukkit.Bukkit;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDismountEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.Plugin;

import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Entities that only exist for single players and ride on real ones there. Clients replace all passengers at once,
 * so everything that mounts such entities has to come through here.
 */
public final class PacketRiders implements Listener {

    /** Riders per viewer and owner on one vehicle. */
    private static final class Mounted {
        private final Entity vehicle;
        private final Map<UUID, Map<Object, int[]>> riders = new HashMap<>();

        private Mounted(Entity vehicle) {
            this.vehicle = vehicle;
        }
    }

    private final Map<Integer, Mounted> vehicles = new HashMap<>();
    /** By vehicle, who has to get its riders again. */
    private Map<Integer, Set<UUID>> changed = new HashMap<>();
    private Map<Integer, Set<UUID>> changedBefore = new HashMap<>();

    public PacketRiders(Plugin plugin) {
        Bukkit.getPluginManager().registerEvents(this, plugin);
    }

    /** Replaces what this owner has on the vehicle. The client has to know the entities already. */
    public void mount(Player viewer, Entity vehicle, Object owner, int... riders) {
        if (riders.length == 0) {
            forget(viewer, vehicle, owner);
            return;
        }
        Mounted mounted = vehicles.computeIfAbsent(vehicle.getEntityId(), id -> new Mounted(vehicle));
        mounted.riders.computeIfAbsent(viewer.getUniqueId(), id -> new IdentityHashMap<>()).put(owner, riders);
        send(viewer, mounted);
    }

    /** For riders that were removed from the client, which dismounts them on its own. */
    public void forget(Player viewer, Entity vehicle, Object owner) {
        Mounted mounted = vehicles.get(vehicle.getEntityId());
        if (mounted == null) {
            return;
        }
        Map<Object, int[]> owners = mounted.riders.get(viewer.getUniqueId());
        if (owners != null && owners.remove(owner) != null && owners.isEmpty()) {
            mounted.riders.remove(viewer.getUniqueId());
            if (mounted.riders.isEmpty()) {
                vehicles.remove(vehicle.getEntityId());
            }
        }
    }

    private static void send(Player viewer, Mounted mounted) {
        Map<Object, int[]> owners = mounted.riders.get(viewer.getUniqueId());
        if (owners == null || !viewer.isOnline()) {
            return;
        }
        List<Entity> real = mounted.vehicle.getPassengers();
        int[] ids = new int[real.size() + owners.values().stream().mapToInt(riders -> riders.length).sum()];
        int i = 0;
        for (Entity passenger : real) {
            ids[i++] = passenger.getEntityId();
        }
        for (int[] riders : owners.values()) {
            for (int rider : riders) {
                ids[i++] = rider;
            }
        }
        ((CraftPlayer) viewer).getHandle().connection.send(passengers(mounted.vehicle.getEntityId(), ids));
    }

    /** For vehicles that only exist in packets themselves. Everything else has to be mounted here. */
    public static ClientboundSetPassengersPacket passengers(int vehicle, int... riders) {
        FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            buffer.writeVarInt(vehicle);
            buffer.writeVarIntArray(riders);
            return ClientboundSetPassengersPacket.STREAM_CODEC.decode(buffer);
        } finally {
            buffer.release();
        }
    }

    private void change(Entity vehicle) {
        Mounted mounted = vehicle == null ? null : vehicles.get(vehicle.getEntityId());
        if (mounted != null) {
            changed.computeIfAbsent(vehicle.getEntityId(), id -> new HashSet<>()).addAll(mounted.riders.keySet());
        }
    }

    private void change(Entity vehicle, Player viewer) {
        if (vehicle != null && vehicles.containsKey(vehicle.getEntityId())) {
            changed.computeIfAbsent(vehicle.getEntityId(), id -> new HashSet<>()).add(viewer.getUniqueId());
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    private void onMount(EntityMountEvent event) {
        change(event.getMount());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    private void onDismount(EntityDismountEvent event) {
        change(event.getDismounted());
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    private void onTrack(PlayerTrackEntityEvent event) {
        change(event.getEntity(), event.getPlayer());
        change(event.getEntity().getVehicle(), event.getPlayer());
    }

    /** The server sends its own list, without our riders, in the tick of a change or in the one after it. */
    @EventHandler
    private void onTickEnd(ServerTickEndEvent event) {
        if (changed.isEmpty() && changedBefore.isEmpty()) {
            return;
        }
        changed.forEach((id, viewers) -> changedBefore.computeIfAbsent(id, vehicle -> new HashSet<>()).addAll(viewers));
        changedBefore.forEach((id, viewers) -> {
            Mounted mounted = vehicles.get(id);
            if (mounted == null) {
                return;
            }
            for (UUID uuid : viewers) {
                Player viewer = Bukkit.getPlayer(uuid);
                if (viewer != null) {
                    send(viewer, mounted);
                }
            }
        });
        changedBefore = changed;
        changed = new HashMap<>();
    }

    @EventHandler(priority = EventPriority.MONITOR)
    private void onQuit(PlayerQuitEvent event) {
        for (Iterator<Mounted> iterator = vehicles.values().iterator(); iterator.hasNext(); ) {
            Mounted mounted = iterator.next();
            mounted.riders.remove(event.getPlayer().getUniqueId());
            if (mounted.riders.isEmpty()) {
                iterator.remove();
            }
        }
    }
}
