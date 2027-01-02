package de.erethon.spellbook.combat;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatBasicsTest {

    @Test
    void looksBackOnlyAsFarAsAllowed() {
        assertEquals(1, PositionHistory.ticksBack(0, 150));
        assertEquals(2, PositionHistory.ticksBack(50, 150));
        assertEquals(3, PositionHistory.ticksBack(400, 150));
        assertEquals(0, PositionHistory.ticksBack(400, 0));
    }

    @Test
    void turnsABlowOnlyAsFarAsTheHelpGoes() {
        Vector blow = new Vector(0, 0, 1);
        Vector near = AimHelp.turn(blow, new Vector(0.1, 0, 1), 15);
        assertEquals(0.1, near.getX() / near.getZ(), 1e-6);
        Vector far = AimHelp.turn(blow, new Vector(1, 0, 0), 15);
        assertEquals(15, Math.toDegrees(far.angle(blow)), 1e-3);
        assertTrue(far.getX() > 0);
        // Across the point where the angle starts over.
        Vector back = AimHelp.turn(new Vector(0.1, 0, -1), new Vector(-0.1, 0, -1), 45);
        assertEquals(0.1, back.getX() / back.getZ(), 1e-6);
    }

    @Test
    void bendsAndStraightensAgain() {
        assertEquals(1, Reactions.bent(2));
        assertEquals(0, Reactions.bent(9));
        assertTrue(Reactions.weightShare(20) < Reactions.weightShare(0.65));
    }
}
