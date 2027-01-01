package de.erethon.spellbook.aoe.telegraph;

import org.bukkit.Location;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelegraphTest {

    private static Location at(double x, double y, double z) {
        return new Location(null, x, y, z);
    }

    @Test
    void knowsWhoStandsInACircle() {
        Telegraph ring = Telegraph.circle(at(10, 64, 10), 5).inner(2);
        assertTrue(ring.covers(at(13, 64, 10)));
        assertFalse(ring.covers(at(11, 64, 10)));
        assertFalse(ring.covers(at(14, 64, 14)));
        assertFalse(ring.covers(at(13, 70, 10)));
    }

    @Test
    void knowsWhoStandsInALane() {
        Telegraph lane = Telegraph.lane(at(0, 64, 0), new Vector(1, 0, 0), 10, 2);
        assertTrue(lane.covers(at(9, 64, 0.9)));
        assertFalse(lane.covers(at(9, 64, 1.1)));
        assertFalse(lane.covers(at(-1, 64, 0)));
        assertFalse(lane.covers(at(0, 64, 9)));
    }

    @Test
    void knowsWhoStandsInACone() {
        Telegraph cone = Telegraph.cone(at(0, 64, 0), 8, 90, new Vector(-1, 0, 0));
        assertTrue(cone.covers(at(-5, 64, 4)));
        assertTrue(cone.covers(at(-5, 64, -4)));
        assertFalse(cone.covers(at(-4, 64, 5)));
        assertFalse(cone.covers(at(5, 64, 0)));
    }
}
