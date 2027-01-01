package de.erethon.hecate.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CombatHudAirTest {

    @Test
    void bubblesOnlyShowWhileAirIsMissing() {
        assertEquals(-1, CombatHud.bubbles(300, 300));
        assertEquals(10, CombatHud.bubbles(299, 300));
        assertEquals(5, CombatHud.bubbles(150, 300));
        assertEquals(1, CombatHud.bubbles(1, 300));
        assertEquals(0, CombatHud.bubbles(-10, 300));
        assertEquals(Component.empty(), CombatHud.air(-1));
    }

    @Test
    void theBubblesReturnToTheOrigin() {
        for (int bubbles = 0; bubbles <= 10; bubbles++) {
            assertEquals(0, width(CombatHud.air(bubbles)), bubbles + " bubbles");
        }
    }

    private static int width(Component line) {
        int width = 0;
        for (char glyph : PlainTextComponentSerializer.plainText().serialize(line).toCharArray()) {
            if (glyph == '\ue630') width += 10;
            else if (glyph == '\ue631') width += 8;
            else if (glyph >= '\ue288') width -= 1 << glyph - '\ue288';
            else width += 1 << glyph - '\ue280';
        }
        return width;
    }
}
