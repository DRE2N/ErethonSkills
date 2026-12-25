package de.erethon.hecate.ui;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BossHealthBarTest {

    /** The client centers the line, so the bar would move if its width changed with the health. */
    @Test
    void keepsItsWidthWhateverTheHealth() {
        for (int pixels = 0; pixels <= BossHealthBar.FILL_WIDTH; pixels++) {
            int width = 0;
            for (char glyph : PlainTextComponentSerializer.plainText().serialize(BossHealthBar.painted(pixels, pixels % 2 == 0, Math.min(BossHealthBar.BREAK_FILL_WIDTH, pixels - 1))).toCharArray()) {
                if (glyph >= 0xE348 && glyph < 0xE350) width += 41;
                else if (glyph >= 0xE338) width += (1 << (glyph - 0xE338) % 8) + 1;
                else if (glyph >= 0xE330) width += 51;
                else if (glyph >= 0xE288) width -= 1 << glyph - 0xE288;
                else width += 1 << glyph - 0xE280;
            }
            assertEquals(200, width, pixels + " pixels");
        }
    }
}
