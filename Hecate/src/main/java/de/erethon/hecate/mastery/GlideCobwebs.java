package de.erethon.hecate.mastery;

import io.papermc.paper.event.entity.EntityInsideBlockEvent;
import io.papermc.paper.math.BlockPosition;
import io.papermc.paper.math.Position;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Lets gliding players pass through cobwebs.
 * The client slows its own player in a cobweb and asks nobody, so the cobwebs along the flight path are air for that client only.
 */
public class GlideCobwebs implements Listener {

    private static final int REACH = 2;
    /** So many ticks of flight are cleared ahead, enough for a slow connection. */
    private static final int TICKS_AHEAD = 12;
    private static final double MIN_AHEAD = 8;
    private static final double MAX_AHEAD = 32;
    /** Cobwebs come back at this distance, so that nobody is caught by one behind or around them. */
    private static final double RETURN_DISTANCE = 4;

    private static final class Flight {
        private final World world;
        private final Set<BlockPosition> hidden = new HashSet<>();
        private Vector last;

        private Flight(Location start) {
            world = start.getWorld();
            last = start.toVector();
        }
    }

    private final Map<UUID, Flight> flights = new HashMap<>();

    /** Has to run every tick. */
    void tick(@NotNull Player player) {
        Flight flight = flights.get(player.getUniqueId());
        boolean gliding = player.isGliding();
        if (flight == null && !gliding) return;
        Location at = player.getLocation();
        if (flight == null || flight.world != at.getWorld()) {
            // The client forgot the old world together with its blocks.
            flights.remove(player.getUniqueId());
            if (!gliding) return;
            flight = new Flight(at);
            flights.put(player.getUniqueId(), flight);
        }
        Map<BlockPosition, BlockData> changes = new HashMap<>();
        Set<BlockPosition> path = gliding ? cobwebs(flight, at) : Set.of();
        for (BlockPosition web : path) {
            if (flight.hidden.add(web)) changes.put(web, Material.AIR.createBlockData());
        }
        flight.hidden.removeIf(web -> {
            if (path.contains(web) || distanceSquared(web, at) < RETURN_DISTANCE * RETURN_DISTANCE) return false;
            if (isLoaded(at.getWorld(), web)) changes.put(web, at.getWorld().getBlockData(web.blockX(), web.blockY(), web.blockZ()));
            return true;
        });
        if (!changes.isEmpty()) player.sendMultiBlockChange(changes);
        if (!gliding && flight.hidden.isEmpty()) flights.remove(player.getUniqueId());
    }

    private Set<BlockPosition> cobwebs(Flight flight, Location at) {
        Vector now = at.toVector();
        // What the server calls the velocity of a player is not how they move.
        Vector step = now.clone().subtract(flight.last);
        flight.last = now;
        double speed = step.length();
        Vector direction = speed < 0.05 ? at.getDirection() : step.multiply(1 / speed);
        double ahead = Math.clamp(speed * TICKS_AHEAD, MIN_AHEAD, MAX_AHEAD);
        Set<BlockPosition> found = new HashSet<>();
        for (double way = 0; way <= ahead; way += REACH) {
            Vector center = now.clone().add(direction.clone().multiply(way));
            for (int x = center.getBlockX() - REACH; x <= center.getBlockX() + REACH; x++) {
                for (int z = center.getBlockZ() - REACH; z <= center.getBlockZ() + REACH; z++) {
                    if (!flight.world.isChunkLoaded(x >> 4, z >> 4)) continue;
                    for (int y = center.getBlockY() - REACH; y <= center.getBlockY() + REACH; y++) {
                        if (flight.world.getType(x, y, z) == Material.COBWEB) found.add(Position.block(x, y, z));
                    }
                }
            }
        }
        return found;
    }

    private static boolean isLoaded(World world, BlockPosition block) {
        return world.isChunkLoaded(block.blockX() >> 4, block.blockZ() >> 4);
    }

    private static double distanceSquared(BlockPosition block, Location at) {
        return at.toVector().distanceSquared(new Vector(block.blockX() + 0.5, block.blockY() + 0.5, block.blockZ() + 0.5));
    }

    /** The server must not slow them either, or it would pull them back. */
    @EventHandler(ignoreCancelled = true)
    public void onInside(EntityInsideBlockEvent event) {
        if (event.getEntity() instanceof Player player && (player.isGliding() || flights.containsKey(player.getUniqueId()))
                && event.getBlock().getType() == Material.COBWEB) event.setCancelled(true);
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        flights.remove(event.getPlayer().getUniqueId());
    }
}
