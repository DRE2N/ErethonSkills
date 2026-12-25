package de.erethon.hecate.combat;

import org.bukkit.Input;
import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static de.erethon.hecate.combat.DodgeState.Tap.*;
import static org.junit.jupiter.api.Assertions.*;

class DodgeDirectionTest {
    @Test
    void forwardStrafingDodgesFullySideways() {
        for (float yaw : new float[]{0, 90, -135, 180}) {
            Vector forward = DodgeListener.direction(yaw, new Keys(true, false, false, false));
            for (boolean left : new boolean[]{true, false}) {
                Vector side = DodgeListener.direction(yaw, new Keys(true, false, left, !left));
                assertEquals(DodgeListener.direction(yaw, new Keys(false, false, left, !left)), side);
                assertEquals(0, forward.dot(side), 1e-8);
                assertEquals(1, side.length(), 1e-8);
            }
        }
        assertEquals(1, DodgeListener.direction(0, new Keys(true, false, true, false)).getX());
        assertEquals(-1, DodgeListener.direction(0, new Keys(true, false, false, true)).getX());
    }

    @Test
    void backwardDiagonalAndNeutralRetainTheirDirections() {
        assertEquals(new Vector(1, 0, -1).normalize(), DodgeListener.direction(0, new Keys(false, true, true, false)));
        assertEquals(new Vector(0, 0, -1), DodgeListener.direction(0, new Keys(false, false, false, false)));
    }

    @Test
    void strafeOnlyUsesFreshLeftOrRightPresses() {
        var key = DodgeConfig.Key.STRAFE;
        var idle = new Keys(false, false, false, false);
        var forward = new Keys(true, false, false, false);
        var back = new Keys(false, true, false, false);
        var left = new Keys(true, false, true, false);
        var right = new Keys(false, true, false, true);
        assertNull(DodgeListener.pressed(key, false, idle, forward));
        assertNull(DodgeListener.pressed(key, false, idle, back));
        assertNull(DodgeListener.pressed(key, false, left, forward));
        assertNull(DodgeListener.pressed(key, false, left, new Keys(false, false, true, false)));
        assertEquals(LEFT, DodgeListener.pressed(key, false, forward, left));
        assertEquals(RIGHT, DodgeListener.pressed(key, false, back, right));
        assertEquals(new Vector(1, 0, 0), DodgeListener.direction(0, left, LEFT));
        assertEquals(new Vector(-1, 0, 0), DodgeListener.direction(0, right, RIGHT));
    }

    @Test
    void backDodgesStraightBackUnlessTurnedOff() {
        var key = DodgeConfig.Key.STRAFE;
        var idle = new Keys(false, false, false, false);
        var back = new Keys(false, true, false, false);
        var backLeft = new Keys(false, true, true, false);
        assertEquals(BACK, DodgeListener.pressed(key, true, idle, back));
        assertEquals(BACK, DodgeListener.pressed(key, true, new Keys(false, false, true, false), backLeft));
        assertEquals(LEFT, DodgeListener.pressed(key, true, back, backLeft));
        assertNull(DodgeListener.pressed(key, true, back, back), "holding it is not another press");
        assertNull(DodgeListener.pressed(key, true, new Keys(true, false, false, false), new Keys(true, true, false, false)));
        assertNull(DodgeListener.pressed(key, true, idle, new Keys(true, false, false, false)));
        assertNull(DodgeListener.pressed(key, false, idle, back));
        for (float yaw : new float[]{0, 90, -135}) {
            Vector expected = DodgeListener.direction(yaw, back);
            assertEquals(0, expected.distance(DodgeListener.direction(yaw, backLeft, BACK)), 1e-8);
        }
    }

    @Test
    void oppositeTapsNeverCombineAndCombatResetClearsPendingTap() {
        var state = new DodgeState();
        var config = DodgeConfig.defaults();
        assertFalse(state.press(LEFT, 1000, config));
        assertFalse(state.press(RIGHT, 1050, config));
        assertFalse(state.press(LEFT, 1100, config));
        assertTrue(state.press(LEFT, 1200, config));
        assertFalse(state.press(RIGHT, 1250, config));
        state.clearInput();
        assertFalse(state.press(RIGHT, 1300, config));
        assertTrue(state.press(RIGHT, 1400, config));
    }

    private record Keys(boolean isForward, boolean isBackward, boolean isLeft, boolean isRight) implements Input {
        public boolean isJump() { return false; }
        public boolean isSneak() { return false; }
        public boolean isSprint() { return true; }
    }
}
