package de.erethon.spellbook.spells.assassin.sharpshooter;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharpshooterMathTest {

    private final ShotCharge charge = new ShotCharge(20, 0.5, 1.75);

    @Test
    void anAimedShotStartsAsAQuickShotAndEndsAtFullPower() {
        assertEquals(0.5, charge.power(0), 1e-9);
        assertEquals(1.125, charge.power(10), 1e-9);
        assertEquals(1.75, charge.power(20), 1e-9);
        assertFalse(charge.isFull(19));
        assertTrue(charge.isFull(20));
    }

    @Test
    void holdingLongerDoesNotAddPower() {
        assertEquals(1.75, charge.power(400), 1e-9);
        assertEquals(1, charge.share(400), 1e-9);
    }

    @Test
    void theBeamTurnsNoFasterThanItsLimit() {
        Vector turned = SingularityCannon.turn(new Vector(1, 0, 0), new Vector(0, 0, 1), Math.toRadians(3));
        assertEquals(3, Math.toDegrees(turned.angle(new Vector(1, 0, 0))), 1e-3);
        assertEquals(87, Math.toDegrees(turned.angle(new Vector(0, 0, 1))), 1e-3);
    }

    @Test
    void theBeamReachesTheViewAndTurnsAroundWithoutBreaking() {
        assertEquals(new Vector(0, 0, 1), SingularityCannon.turn(new Vector(0.01, 0, 1).normalize(), new Vector(0, 0, 1), Math.toRadians(3)));
        Vector back = SingularityCannon.turn(new Vector(1, 0, 0), new Vector(-1, 0, 0), Math.toRadians(3));
        assertEquals(1, back.length(), 1e-6);
        assertTrue(Double.isFinite(back.getX()));
    }
}
