package de.erethon.spellbook.aoe.telegraph;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TelegraphDataTest {

    private static Map<Integer, Integer> slots(int[] payload) {
        Map<Integer, Integer> slots = new HashMap<>();
        for (int i = 0; i < payload.length; i += 2) {
            slots.put(payload[i], payload[i + 1]);
        }
        return slots;
    }

    @Test
    void packsTheValuesTheShaderReads() {
        Map<Integer, Integer> slots = slots(TelegraphData.encode(2, TelegraphData.CONE, 3, TelegraphData.DANGER, 24_005, 20, 30,
                5.5, 0, 5, 1, Math.PI / 2, Math.PI / 4, 0xFF2A1C, 0xFF7A4A, -1, 44));
        int first = 512 + 2 * 16;
        assertEquals(0xE72301, slots.get(first + 6));
        assertEquals(5, slots.get(first + 7));
        assertEquals(20 << 12 | 30, slots.get(first + 8));
        assertEquals(176 << 12, slots.get(first + 9));
        assertEquals(160 << 12 | 32, slots.get(first + 10));
        assertEquals(1024 << 12 | 1024, slots.get(first + 11));
        assertEquals(0xFF2A1C, slots.get(first + 12));
        assertEquals(0xFFFFFF, slots.get(first + 14));
        assertEquals(0x7E3C2C, slots.get(first + 15));
        assertTrue(slots.containsKey(TelegraphData.MATRIX_SLOT));
    }

    @Test
    void packsANudge() {
        Map<Integer, Integer> slots = slots(TelegraphData.encodeNudge(0, 1, 0.004, 100, 6));
        assertEquals(TelegraphData.NUDGE, slots.get(512 + 6) >> 12 & 3);
        assertEquals(4 * 32 << 12, slots.get(512 + 9));
        // A quarter turn is all the way to the right.
        assertEquals(1024, slots.get(512 + 11) >> 12);
    }

    @Test
    void everyVolumeFitsIntoTheFlags() {
        int others = TelegraphData.DANGER | TelegraphData.STRIKE | TelegraphData.TIMER | TelegraphData.DIRECTIONAL | TelegraphData.GATHER;
        for (TelegraphVolume volume : TelegraphVolume.values()) {
            int bits = TelegraphData.volumeFlags(volume), shape = TelegraphData.CONE | TelegraphData.volumeShape(volume);
            assertEquals(bits, bits & 255);
            assertEquals(0, bits & others);
            assertTrue(shape < 16);
            // The way the shader puts them back together.
            assertEquals(volume.ordinal(), bits >> 5 & 7 | (shape >> 2) << 3);
            assertEquals(TelegraphData.CONE, shape & 3);
        }
    }

    @Test
    void everyStyleFitsIntoItsBits() {
        for (TelegraphStyle style : TelegraphStyle.values()) {
            Map<Integer, Integer> slots = slots(TelegraphData.encode(0, TelegraphData.CIRCLE, style.ordinal(), TelegraphData.DANGER, 0, 0, 0,
                    23, 0, 5, 0, 0, 0, 0, 0, -1, 0));
            int header = slots.get(512 + 6), size = slots.get(512 + 9);
            assertEquals(TelegraphData.CIRCLE, header >> 12 & 15);
            assertEquals(23 * 32, size >> 12);
            // The way the shader puts them back together.
            assertEquals(style.ordinal(), (header >> 8 & 15) + 16 * Math.round((size & 4095) / 32f));
        }
    }

    @Test
    void onlyDoomLooksTheSameWithEveryWarningColour() {
        for (TelegraphStyle style : TelegraphStyle.values()) assertEquals(style.ordinal() > 15, style.isUnmistakable());
    }

    @Test
    void staysInsideTheValueRange() {
        for (int value : TelegraphData.encode(31, 1, 7, 255, -1, 99_999, 99_999, 999, 999, 999, 999, -20, 99, -1, -1, 1, -1)) {
            assertTrue(value >= 0 && value <= 0xFFFFFF, "Out of range: " + value);
        }
    }

    @Test
    void everyTelegraphHasItsOwnSlots() {
        Set<Integer> used = new HashSet<>();
        for (int block = 0; block < TelegraphData.MAX_TELEGRAPHS; block++) {
            for (int slot : slots(TelegraphData.encode(block, 0, 0, 0, 0, 0, 0, 1, 1, 1, 0, 0, 0, 0, 0, -1, 0)).keySet()) {
                assertTrue(slot == TelegraphData.MATRIX_SLOT || used.add(slot) && slot < 1024);
            }
            assertTrue(used.add(TelegraphData.encodeRider(block)[0]));
        }
    }
}
