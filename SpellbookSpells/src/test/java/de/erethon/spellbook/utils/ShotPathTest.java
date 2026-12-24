package de.erethon.spellbook.utils;

import org.bukkit.util.Vector;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShotPathTest {

    @Test
    void distancesAreMeasuredAlongTheBend() {
        ShotPath path = ShotPath.of(List.of(new Vector(0, 5, 0), new Vector(3, 1, 0), new Vector(13, 1, 0)));

        assertEquals(15, path.length(), 1e-9);
        assertEquals(new Vector(3, 1, 0), path.at(5));
        assertEquals(new Vector(7, 1, 0), path.at(9));
        assertEquals(new Vector(13, 1, 0), path.at(99));
    }

    @Test
    void aShotLevelsOutAboveTheFloor() {
        Vector bend = ShotPath.bend(new Vector(0, 1.6, 0), new Vector(1, -0.35, 0).normalize(), 0.9);

        assertEquals(0.9, bend.getY(), 1e-9);
        assertEquals(2, bend.getX(), 1e-9);
    }

    @Test
    void aShotThatStartsLowDoesNotClimb() {
        assertEquals(new Vector(0, 0.5, 0),
                ShotPath.bend(new Vector(0, 0.5, 0), new Vector(1, -0.2, 0).normalize(), 0.9));
    }
}
