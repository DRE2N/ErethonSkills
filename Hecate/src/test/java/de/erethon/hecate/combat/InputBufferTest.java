package de.erethon.hecate.combat;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class InputBufferTest {

    private final InputBuffer buffer = new InputBuffer();
    private final List<String> casts = new ArrayList<>();
    private long now = 1000;

    private boolean press(String skill, long readyAt) {
        return buffer.offer(now, 250, () -> readyAt - now, () -> casts.add(skill));
    }

    private void tickAt(long time) {
        now = time;
        buffer.tick(now);
    }

    @Test
    void castsAnEarlyPressOnceWhenReady() {
        assertTrue(press("a", 1200));
        tickAt(1150);
        assertEquals(List.of(), casts);
        tickAt(1200);
        tickAt(1250);
        assertEquals(List.of("a"), casts);
    }

    @Test
    void ignoresPressesThatAreTooEarlyOrAlreadyReady() {
        assertFalse(press("early", 1251));
        assertFalse(press("ready", 1000));
        tickAt(1300);
        assertEquals(List.of(), casts);
    }

    @Test
    void lastPressWins() {
        press("a", 1200);
        press("b", 1100);
        tickAt(1200);
        assertEquals(List.of("b"), casts);
    }

    @Test
    void tooEarlyPressKeepsTheRememberedOne() {
        press("a", 1200);
        press("b", 9000);
        tickAt(1200);
        assertEquals(List.of("a"), casts);
    }

    @Test
    void dropsPressesWhenTheCooldownGrowsOrTheServerStalls() {
        long[] readyAt = {1200};
        buffer.offer(now, 250, () -> readyAt[0] - now, () -> casts.add("a"));
        readyAt[0] = 5000;
        tickAt(1351);
        tickAt(5000);
        press("b", 5100);
        tickAt(9000);
        assertEquals(List.of(), casts);
    }

    @Test
    void clearForgetsThePress() {
        press("a", 1200);
        buffer.clear();
        tickAt(1200);
        assertEquals(List.of(), casts);
    }
}
