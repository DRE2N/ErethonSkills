package de.erethon.hecate.ui;

import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class OmenBarTest {

    /** The client centers the line, so the needle would move if its width changed with the time. */
    @Test
    void keepsItsWidthWhateverTheTime() {
        for (OmenBar.Mood mood : OmenBar.Mood.values()) for (int pixels = 0; pixels <= OmenBar.FILL_WIDTH; pixels += 2) {
            int width = 0;
            for (char glyph : PlainTextComponentSerializer.plainText().serialize(OmenBar.painted(mood, pixels)).toCharArray()) {
                if (glyph >= 0xE368) width += (1 << (glyph - 0xE368) % 8) + 1;
                else if (glyph >= 0xE364) width += 17;
                else if (glyph >= 0xE360) width += 41;
                else if (glyph >= 0xE288) width -= 1 << glyph - 0xE288;
                else width += 1 << glyph - 0xE280;
            }
            assertEquals(OmenBar.FRAME_WIDTH, width, pixels + " pixels");
        }
    }
}
