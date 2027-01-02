package de.erethon.spellbook.utils;

import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FacingTest {

    private static final Vector NORTH = new Vector(0, 0, -1);

    @Test
    void onlyTheBackCounts() {
        assertTrue(Facing.isBehind(NORTH, new Vector(0, 0, 2), 70));
        assertTrue(Facing.isBehind(NORTH, new Vector(2, 0, 1), 70));
        assertFalse(Facing.isBehind(NORTH, new Vector(2, 0, 1), 40));
        assertFalse(Facing.isBehind(NORTH, new Vector(2, 0, 0), 70));
        assertFalse(Facing.isBehind(NORTH, new Vector(0, 0, -2), 70));
    }

    @Test
    void nobodyLooksPastALongBossWithItsHeadUnderTheCrosshair() {
        Vector eye = new Vector(0, 1.6, 0);
        // It looks east, five blocks away, and its body lies to the left.
        BoundingBox body = new BoundingBox(-9, 0, -9.6, 2, 7.5, -5);
        assertEquals(0, Facing.lookingPast(eye, NORTH, body, 3.6));
        assertTrue(Facing.lookingPast(eye, new Vector(1, 0, -1).normalize(), body, 3.6) > 0);
        assertEquals(5, Facing.distance(eye, body), 1.0E-6);
        assertEquals(0, Facing.distance(new Vector(0, 1, -7), body));
    }

    @Test
    void whoeverIsCloserToTheCrosshairComesFirst() {
        Vector eye = new Vector(0, 1.6, 0);
        double ahead = Facing.lookingPast(eye, NORTH, new BoundingBox(-0.3, 0, -5.3, 0.3, 1.8, -4.7), 0.6);
        double aside = Facing.lookingPast(eye, NORTH, new BoundingBox(0.7, 0, -5.3, 1.3, 1.8, -4.7), 0.6);
        assertTrue(ahead < aside);
        assertEquals(Math.atan2(1, 5), aside, 0.1);
    }

    @Test
    void someoneInTheSamePlaceIsNotBehind() {
        assertFalse(Facing.isBehind(NORTH, new Vector(), 70));
        assertFalse(Facing.isBehind(new Vector(), new Vector(0, 0, 2), 70));
    }
}
