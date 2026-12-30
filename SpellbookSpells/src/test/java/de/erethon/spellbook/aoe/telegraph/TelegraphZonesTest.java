package de.erethon.spellbook.aoe.telegraph;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelegraphZonesTest {

    private final World dungeon = proxy(World.class, null);
    private final World otherDungeon = proxy(World.class, null);
    private final Entity boss = proxy(Entity.class, dungeon);
    private final UUID west = UUID.randomUUID(), east = UUID.randomUUID(), nobody = UUID.randomUUID();
    private final Location inWest = new Location(dungeon, -5, 0, 0), inEast = new Location(dungeon, 5, 0, 0), outside = new Location(dungeon, 0, 90, 0);
    private final TelegraphZones zones = new TelegraphZones();

    private static <T> T proxy(Class<T> type, World world) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (self, method, args) -> switch (method.getName()) {
            case "getWorld" -> world;
            case "equals" -> self == args[0];
            case "hashCode" -> System.identityHashCode(self);
            default -> null;
        }));
    }

    private void divide() {
        zones.isolate(west, boss, place -> place.getY() < 50 && place.getX() < 0);
        zones.isolate(east, boss, place -> place.getY() < 50 && place.getX() > 0);
    }

    @Test
    void everyoneOnlySeesTheirOwnZone() {
        assertTrue(zones.isVisibleTo(west, inEast));
        divide();
        assertTrue(zones.isVisibleTo(west, inWest));
        assertFalse(zones.isVisibleTo(west, inEast));
        assertFalse(zones.isVisibleTo(west, outside));
        assertTrue(zones.isVisibleTo(east, inEast));
        assertFalse(zones.isVisibleTo(nobody, inEast));
        assertTrue(zones.isVisibleTo(nobody, outside));
    }

    @Test
    void theSamePlaceInAnotherWorldIsNotPartOfIt() {
        divide();
        assertTrue(zones.isVisibleTo(nobody, new Location(otherDungeon, -5, 0, 0)));
    }

    @Test
    void releasedPlayersSeeEverythingAgain() {
        divide();
        zones.release(west);
        assertFalse(zones.isVisibleTo(west, inEast));
        zones.releaseAll(proxy(Entity.class, dungeon));
        assertTrue(zones.isVisibleTo(east, inEast));
        assertFalse(zones.isVisibleTo(east, inWest));
        zones.releaseAll(boss);
        assertTrue(zones.isVisibleTo(west, inEast));
        assertTrue(zones.isVisibleTo(east, inWest));
    }

    @Test
    void zonesEndWhenTheirTimeIsOver() {
        divide();
        zones.releaseIf((player, owner) -> player.equals(east) && owner == boss);
        assertTrue(zones.isVisibleTo(east, outside));
        assertFalse(zones.isVisibleTo(west, outside));
    }

    @Test
    void aConditionMayChangeThePlaceItGets() {
        zones.isolate(west, boss, place -> place.add(10, 0, 0).getX() > 0);
        assertTrue(zones.isVisibleTo(west, inWest));
        assertEquals(-5, inWest.getX());
    }

    @Test
    void aLaneCountsWhereItBegins() {
        for (Vector way : new Vector[]{new Vector(1, 0, 0), new Vector(0, 0, -1), new Vector(-3, 0, 4)}) {
            Location origin = Telegraph.lane(inWest, way, 8, 2).origin();
            assertEquals(0, origin.distance(inWest), 1e-6);
        }
        assertEquals(0, Telegraph.circle(inEast, 3).origin().distance(inEast), 1e-6);
    }

    @Test
    void aMarkForSomePlayersIsForNobodyElse() {
        Player first = proxy(Player.class, dungeon), second = proxy(Player.class, dungeon);
        Telegraph mark = Telegraph.circle(inWest, 3).onlyFor(first::equals);
        assertTrue(mark.isVisibleTo(first));
        assertFalse(mark.isVisibleTo(second));
        assertFalse(mark.onlyFor(second::equals).isVisibleTo(first));
        assertFalse(Telegraph.circle(inWest, 3).by(second).onlyFor(first::equals).isVisibleTo(second));
    }
}
