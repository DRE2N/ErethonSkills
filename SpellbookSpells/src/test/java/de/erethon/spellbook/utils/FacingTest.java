package de.erethon.spellbook.utils;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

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
    void someoneInTheSamePlaceIsNotBehind() {
        assertFalse(Facing.isBehind(NORTH, new Vector(), 70));
        assertFalse(Facing.isBehind(new Vector(), new Vector(0, 0, 2), 70));
    }
}
