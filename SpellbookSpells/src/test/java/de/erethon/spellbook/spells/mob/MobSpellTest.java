package de.erethon.spellbook.spells.mob;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MobSpellTest {

    private static final double PLAYER = 0.6;

    @Test
    void aLaneHitsWhatWasShown() {
        assertTrue(Strike.isInLane(1, 0, PLAYER, 3, 1.2));
        assertTrue(Strike.isInLane(3, 0.6, PLAYER, 3, 1.2));
        assertFalse(Strike.isInLane(-1, 0, PLAYER, 3, 1.2));
        assertFalse(Strike.isInLane(3.5, 0, PLAYER, 3, 1.2));
        assertFalse(Strike.isInLane(2, 1, PLAYER, 3, 1.2));
        assertFalse(Strike.isInLane(2, -1, PLAYER, 3, 1.2));
    }

    @Test
    void aConeHitsWhatIsInFrontAndWhatTouchesTheMob() {
        assertTrue(Strike.isInCone(2, 0, 100));
        assertTrue(Strike.isInCone(1, 1.1, 100));
        assertFalse(Strike.isInCone(1, 1.3, 100));
        assertFalse(Strike.isInCone(-2, 0, 100));
        assertTrue(Strike.isInCone(-0.5, 0, 100));
    }

    @Test
    void whatIsThrownLandsWhereItWasThrownAt() {
        assertEquals(0, Lob.arc(0, 3), 1e-9);
        assertEquals(3, Lob.arc(0.5, 3), 1e-9);
        assertEquals(0, Lob.arc(1, 3), 1e-9);
        assertEquals(Lob.SHORTEST_FLIGHT, Lob.flight(1));
        assertEquals(Lob.LONGEST_FLIGHT, Lob.flight(30));
        assertTrue(Lob.flight(8) < Lob.flight(12));
    }

    @Test
    void theBreathGoesFromTheRightToTheLeft() {
        assertEquals(27, SweepingBreath.headAt(14, 14, 30, 27), 1e-9);
        assertEquals(0, SweepingBreath.headAt(22, 14, 30, 27), 1e-9);
        assertEquals(-27, SweepingBreath.headAt(30, 14, 30, 27), 1e-9);
        assertTrue(SweepingBreath.burns(27, 3, 1.5, 5.5, 14));
        assertFalse(SweepingBreath.burns(27, 3, -1.5, 5.5, 14));
        assertTrue(SweepingBreath.burns(-27, 3, -1.5, 5.5, 14));
        assertFalse(SweepingBreath.burns(0, 6, 0, 5.5, 14));
    }
}
