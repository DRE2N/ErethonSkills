package de.erethon.hecate.mastery;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GrappleTest {

    private static final Vector NORTH = new Vector(0, 0, -1);

    @Test
    void aimsOnlyAtAnchorsInReachAndInView() {
        assertTrue(Grapple.aimOffset(new Vector(1, 0, -20), NORTH) < 1);
        assertEquals(Double.MAX_VALUE, Grapple.aimOffset(new Vector(0, 0, -40), NORTH), "too far");
        assertEquals(Double.MAX_VALUE, Grapple.aimOffset(new Vector(0, 0, 20), NORTH), "behind");
        assertEquals(Double.MAX_VALUE, Grapple.aimOffset(new Vector(8, 0, -20), NORTH), "beside the crosshair");
    }

    /** Every start inside the range has to arrive before the rope times out. */
    @Test
    void theRopeReachesItsAnchor() {
        for (boolean swing : new boolean[]{false, true}) {
            for (Vector start : new Vector[]{new Vector(), new Vector(0.8, -0.5, 0), new Vector(-0.9, 0.4, 0.9)}) {
                Vector position = new Vector();
                Vector velocity = start.clone();
                Vector anchor = new Vector(0, 18, -26);
                int ticks = 0;
                double distance = anchor.length();
                while (distance >= Grapple.ARRIVED && ticks++ < Grapple.MAX_TICKS) {
                    Vector direction = anchor.clone().subtract(position).multiply(1 / distance);
                    velocity = Grapple.pullVelocity(velocity, direction, swing, ticks);
                    position.add(velocity);
                    distance = anchor.distance(position);
                }
                assertTrue(ticks < Grapple.MAX_TICKS, "swing " + swing + " from " + start);
            }
        }
    }
}
