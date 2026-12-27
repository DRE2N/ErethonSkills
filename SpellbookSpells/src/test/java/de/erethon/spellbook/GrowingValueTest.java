package de.erethon.spellbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GrowingValueTest {

    @Test
    void growsBetweenItsLimits() {
        assertEquals(5, Spellbook.grow(0, 5, 10), 0.001);
        assertEquals(7.5, Spellbook.grow(0.5, 5, 10), 0.001);
        assertEquals(10, Spellbook.grow(3, 5, 10), 0.001);
        assertEquals(5, Spellbook.grow(-1, 5, 10), 0.001);
    }
}
