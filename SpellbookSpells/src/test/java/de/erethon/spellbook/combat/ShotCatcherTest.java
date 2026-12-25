package de.erethon.spellbook.combat;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShotCatcherTest {

    private static final Vector ORIGIN = new Vector(0, 1, 0);
    private static final Vector EAST = new Vector(1, 0, 0);

    @Test
    void aShotThroughTheBallMeetsItAtItsMiddle() {
        assertEquals(10, ShotCatcher.meets(ORIGIN, EAST, 32, new Vector(10, 1.5, 0), 0.8), 1e-9);
    }

    @Test
    void aShotThatPassesOutsideDoesNotCount() {
        assertEquals(-1, ShotCatcher.meets(ORIGIN, EAST, 32, new Vector(10, 2, 0), 0.8));
        assertEquals(-1, ShotCatcher.meets(ORIGIN, EAST, 32, new Vector(-5, 1, 0), 0.8));
    }

    @Test
    void aShotThatEndsBeforeTheBallDoesNotCount() {
        assertEquals(-1, ShotCatcher.meets(ORIGIN, EAST, 8, new Vector(10, 1, 0), 0.8));
    }
}
