package de.erethon.spellbook.spells;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CooldownGateTest {

    @Test
    void aSkillIsBlockedUntilItsCooldownIsOver() {
        assertTrue(SpellbookBaseSpell.onCooldown(1_000L, 1_000L, 9_000));
        assertTrue(SpellbookBaseSpell.onCooldown(1_000L, 9_999L, 9_000));
        assertFalse(SpellbookBaseSpell.onCooldown(1_000L, 10_000L, 9_000));
    }

    @Test
    void skillsWithoutCooldownAndUnusedSkillsAreAlwaysReady() {
        assertFalse(SpellbookBaseSpell.onCooldown(1_000L, 1_000L, 0));
        assertFalse(SpellbookBaseSpell.onCooldown(null, 1_000L, 9_000));
    }
}
