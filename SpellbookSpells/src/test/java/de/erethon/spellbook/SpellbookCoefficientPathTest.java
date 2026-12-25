package de.erethon.spellbook;

import org.bukkit.configuration.MemoryConfiguration;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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

    @Test
    void theDamageSectionIsUsedWhenThereIsNoDirectCoefficient() {
        MemoryConfiguration data = new MemoryConfiguration();
        assertNull(Spellbook.defaultCoefficientPath(data, false, "minecraft:advantage_physical"));
        data.set("coefficients.entities.damage.minecraft:advantage_physical", 7.0);
        assertEquals("coefficients.entities.damage.minecraft:advantage_physical",
                Spellbook.defaultCoefficientPath(data, false, "minecraft:advantage_physical"));
        assertNull(Spellbook.defaultCoefficientPath(data, true, "minecraft:advantage_physical"));
        assertNull(Spellbook.defaultCoefficientPath(data, false, "minecraft:advantage_magical"));
        data.set("coefficients.entities.minecraft:advantage_physical", 2.0);
        assertEquals("coefficients.entities.minecraft:advantage_physical",
                Spellbook.defaultCoefficientPath(data, false, "minecraft:advantage_physical"));
    }
}
