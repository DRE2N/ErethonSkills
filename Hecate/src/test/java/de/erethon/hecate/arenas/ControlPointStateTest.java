package de.erethon.hecate.arenas;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ControlPointStateTest {

    private final ControlPointState point = new ControlPointState(new CapturePointDefinition("a", null, 5, 1, 8, 5));

    @Test
    void capturingTakesTheConfiguredSeconds() {
        contest(0, 8 * 20 - 1);
        assertEquals(-1, point.getOwner());
        contest(0, 1);
        assertEquals(0, point.getOwner());

        contest(1, 5 * 20 - 1);
        assertEquals(0, point.getOwner());
        contest(1, 1);
        assertEquals(1, point.getOwner());
    }

    @Test
    void progressFadesAsFastAsItGrew() {
        contest(0, 80);
        assertEquals(0.5f, point.getProgress());
        contest(-1, 40);
        assertEquals(0.25f, point.getProgress());
        contest(-1, 60);
        assertEquals(0, point.getProgress());
    }

    private void contest(int team, int ticks) {
        for (int i = 0; i < ticks; i++) point.contest(team);
    }
}
