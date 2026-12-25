package de.erethon.spellbook.spells.vfx;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillSoundTest {

    @Test
    void hitsOnAGroupSoundOnce() {
        assertEquals(1, SkillSound.repeated(Integer.MAX_VALUE, 0));
        assertEquals(0, SkillSound.repeated(0, 1));
    }

    @Test
    void repeatsGetQuieterButStayAudible() {
        float once = SkillSound.repeated(10, 1);
        float often = SkillSound.repeated(10, 3);
        assertTrue(once < 1 && often < once);
        assertTrue(SkillSound.repeated(10, 40) > 0.3f);
    }
}
