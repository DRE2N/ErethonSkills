package de.erethon.hecate.ui;

import net.kyori.adventure.text.Component;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatHudLiveTest {

    private final CombatHud.Live live = new CombatHud.Live();

    @Test
    void anUnchangedLineIsRepeatedBeforeItFades() {
        assertTrue(live.shouldSend(Component.text("bar"), 100));
        assertFalse(live.shouldSend(Component.text("bar"), 119));
        assertTrue(live.shouldSend(Component.text("bar"), 120));
        assertFalse(live.shouldSend(Component.text("bar"), 121));
    }

    @Test
    void aNewOrLostLineGoesOutAtOnce() {
        live.shouldSend(Component.text("bar"), 100);
        assertTrue(live.shouldSend(Component.text("other"), 101));
        live.forget();
        assertTrue(live.shouldSend(Component.text("other"), 102));
    }
}
