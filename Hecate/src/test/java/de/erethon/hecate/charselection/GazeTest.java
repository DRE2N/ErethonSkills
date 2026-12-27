package de.erethon.hecate.charselection;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Uses the lobby of the live server: five pedestals four blocks apart, six blocks in front of the player. */
class GazeTest {

    private static final Vector EYE = new Vector(6, 1.6, 0);
    private static final List<Vector> ROW = IntStream.rangeClosed(-2, 2).mapToObj(i -> new Vector(0, 0, i * 4)).toList();

    @Test
    void findsEveryPedestalFromTheArrivalSpot() {
        for (int i = 0; i < ROW.size(); i++) {
            for (double height : new double[]{0.2, 1.5, 3}) {
                assertEquals(i, Gaze.target(EYE, ROW.get(i).clone().add(new Vector(0, height, 0)).subtract(EYE), ROW));
            }
        }
    }

    @Test
    void ignoresLooksElsewhere() {
        assertEquals(-1, Gaze.target(EYE, new Vector(1, 0, 0), ROW), "behind");
        assertEquals(-1, Gaze.target(EYE, new Vector(-6, 0, 2), ROW), "between two");
        assertEquals(-1, Gaze.target(EYE, new Vector(-1, -1, 0), ROW), "at the ground");
        assertEquals(-1, Gaze.target(EYE, new Vector(0, 1, 0), ROW), "straight up");
    }

    @Test
    void reachesWhoeverStandsNextToThePlayer() {
        assertEquals(2, Gaze.target(new Vector(1, 1.6, 0.5), new Vector(-1, 0, 0), ROW));
    }
}
