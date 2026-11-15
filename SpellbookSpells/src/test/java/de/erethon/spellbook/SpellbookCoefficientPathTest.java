package de.erethon.spellbook;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpellbookCoefficientPathTest {

    @Test
    void directCoefficientsUseTheSelectedTargetGroup() {
        assertEquals("coefficients.players.minecraft:advantage_physical",
                Spellbook.coefficientPath(true, null, "minecraft:advantage_physical"));
        assertEquals("coefficients.entities.minecraft:advantage_physical",
                Spellbook.coefficientPath(false, null, "minecraft:advantage_physical"));
    }

    @Test
    void namedCoefficientsUseTheSelectedTargetGroup() {
        assertEquals("coefficients.players.damage.minecraft:advantage_magical",
                Spellbook.coefficientPath(true, "damage", "minecraft:advantage_magical"));
        assertEquals("coefficients.entities.damage.minecraft:advantage_magical",
                Spellbook.coefficientPath(false, "damage", "minecraft:advantage_magical"));
    }
}
