package de.erethon.hecate.mastery;

import org.bukkit.Input;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WallLeapTest {
    private static final Vector NORMAL = new Vector(1, 0, 0);

    @Test
    void glancingContactPreservesSpeedAlongWall() {
        var incoming = new Vector(-0.15, -0.5, 0.94);
        var result = MasteryListener.wallImpulse(incoming, NORMAL, new Vector());
        assertEquals(0.94, result.getZ(), 1e-8);
        assertTrue(result.getX() > 0 && result.getX() < 0.4);
        assertEquals(0.8, result.getY(), 1e-8);
    }

    @Test
    void strafingWhileFacingWallSteersWithoutReversingMomentum() {
        var right = MasteryListener.movementWish(90, new Keys(false, false, false, true));
        var incoming = new Vector(-0.3, 0, 0.6);
        var result = MasteryListener.wallImpulse(incoming, NORMAL, right);
        assertEquals(0.44, result.getZ(), 1e-8);
        var left = MasteryListener.movementWish(90, new Keys(false, false, true, false));
        assertEquals(0.75, MasteryListener.wallImpulse(incoming, NORMAL, left).getZ(), 1e-8);
    }

    @Test
    void fastOutgoingLeapRetainsSpeedWithoutStackingExtraBoost() {
        var incoming = new Vector(0.7, 0.9, 0.88);
        var forward = MasteryListener.movementWish(0, new Keys(true, false, false, false));
        assertEquals(incoming, MasteryListener.wallImpulse(incoming, NORMAL, forward));
    }

    private record Keys(boolean isForward, boolean isBackward, boolean isLeft, boolean isRight) implements Input {
        public boolean isJump() { return true; }
        public boolean isSneak() { return false; }
        public boolean isSprint() { return false; }
    }
}
