package de.erethon.spellbook.combat;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ControlImmunityTest {

    private final ControlImmunity.Settings settings = new ControlImmunity.Settings(40, 120, 100);

    @Test
    void theTimeWithoutControlIsAsLongAsTheControlWithinLimits() {
        ControlImmunity.Record record = new ControlImmunity.Record();
        record.begins(0, 0);
        assertEquals(40, record.ends(10, settings));
        assertTrue(record.refuses(49, 0, settings));
        assertFalse(record.refuses(50, 0, settings));

        record.begins(100, 0);
        assertEquals(80, record.ends(180, settings));
        record.begins(1000, 0);
        assertEquals(120, record.ends(2000, settings));
    }

    @Test
    void aRunningControlCannotBeAddedToWithoutEnd() {
        ControlImmunity.Record record = new ControlImmunity.Record();
        assertFalse(record.refuses(0, 0, settings));
        record.begins(0, 0);
        assertFalse(record.refuses(30, 20, settings));
        record.begins(30, 20);
        assertTrue(record.refuses(70, 30, settings));
    }
}
