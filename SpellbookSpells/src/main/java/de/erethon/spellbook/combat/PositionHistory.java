package de.erethon.spellbook.combat;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Where players were in the last ticks. What a player sees of others is as old as the connection is slow, so skills look
 * for them where the caster saw them. Whoever dodged in time is not hit anyway.
 */
public final class PositionHistory {

    private static final int TICKS = 8;
    /** A jump like this was a teleport, and nobody is hit where they teleported away from. */
    private static final double TELEPORT = 4;

    private static final class Track {
        private final Vector[] places = new Vector[TICKS];
        private World world;
        private int newest = -1;
        private int known;
    }

    private final Map<UUID, Track> tracks = new HashMap<>();

    void record(Player player) {
        Track track = tracks.computeIfAbsent(player.getUniqueId(), id -> new Track());
        Vector place = player.getLocation().toVector();
        if (track.world != player.getWorld() || track.known > 0 && track.places[track.newest].distanceSquared(place) > TELEPORT * TELEPORT) {
            track.world = player.getWorld();
            track.known = 0;
        }
        track.newest = (track.newest + 1) % TICKS;
        track.places[track.newest] = place;
        track.known = Math.min(track.known + 1, TICKS);
    }

    void forget(UUID player) {
        tracks.remove(player);
    }

    /** How far a player moved in the last tick. */
    @NotNull Vector speed(Player player) {
        Track track = tracks.get(player.getUniqueId());
        if (track == null || track.known < 2) return new Vector();
        return track.places[track.newest].clone().subtract(track.places[Math.floorMod(track.newest - 1, TICKS)]);
    }

    /** @return the feet of the target where the viewer saw them when they pressed the key */
    public @NotNull Location seenBy(@NotNull LivingEntity viewer, @NotNull LivingEntity target) {
        Location now = target.getLocation();
        if (!(viewer instanceof Player player) || !(target instanceof Player)) return now;
        Track track = tracks.get(target.getUniqueId());
        int ticks = ticksBack(player.getPing(), CombatFeel.current().rewindMillis());
        if (track == null || track.known == 0 || ticks == 0 || track.world != now.getWorld()) return now;
        Vector place = track.places[Math.floorMod(track.newest - Math.min(ticks, track.known) + 1, TICKS)];
        if (place.distanceSquared(now.toVector()) > TELEPORT * TELEPORT) return now;
        return now.set(place.getX(), place.getY(), place.getZ());
    }

    /** The client draws others a tick behind on top of the way there and back. */
    static int ticksBack(int ping, int mostMillis) {
        if (mostMillis <= 0) return 0;
        return Math.min(Math.round((Math.max(0, ping) + 50) / 50f), Math.min(TICKS, mostMillis / 50));
    }
}
