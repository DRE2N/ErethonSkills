package de.erethon.spellbook.aoe.telegraph;

import org.bukkit.Location;
import org.bukkit.entity.Entity;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Predicate;

/** Players who only see what happens in their own part of a place, such as one side of a wall. */
final class TelegraphZones {

    private record Zone(Entity owner, Predicate<Location> inside) {

        /** Dungeons exist several times at the same coordinates, each in its own world. */
        private boolean contains(Location place) {
            return owner.getWorld() == place.getWorld() && inside.test(place.clone());
        }
    }

    private final Map<UUID, Zone> zones = new HashMap<>();

    void isolate(UUID player, Entity owner, Predicate<Location> inside) {
        zones.put(player, new Zone(owner, inside));
    }

    void release(UUID player) {
        zones.remove(player);
    }

    void releaseAll(Entity owner) {
        zones.values().removeIf(zone -> zone.owner.equals(owner));
    }

    /** @param over gets a player and the owner of their zone */
    void releaseIf(BiPredicate<UUID, Entity> over) {
        zones.entrySet().removeIf(entry -> over.test(entry.getKey(), entry.getValue().owner));
    }

    boolean isEmpty() {
        return zones.isEmpty();
    }

    boolean isVisibleTo(UUID viewer, Location place) {
        Zone own = zones.get(viewer);
        return own != null ? own.contains(place) : zones.values().stream().noneMatch(zone -> zone.contains(place));
    }
}
