package de.erethon.hecate.progression;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class LevelBonusTest {

    private static YamlConfiguration yaml(String text) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(text);
        return yaml;
    }

    @Test
    void risesFromTheFirstToTheLastLevel() {
        LevelBonus line = new LevelBonus(0, 19, 1, 1);
        assertEquals(0, line.valueAt(1));
        assertEquals(9, line.valueAt(10), 1e-9);
        assertEquals(19, line.valueAt(20));
        assertEquals(19, line.valueAt(80));
    }

    @Test
    void canChangeOnlyEveryFewLevels() {
        LevelBonus energy = new LevelBonus(100, 140, 1, 5);
        assertEquals(100, energy.valueAt(4));
        assertEquals(110, energy.valueAt(5));
        assertEquals(110, energy.valueAt(9));
        assertEquals(140, energy.valueAt(20));
    }

    @Test
    void readsNumbersAndCurvesAndReportsMistakes() throws InvalidConfigurationException {
        var problems = new ArrayList<String>();
        var bonuses = LevelBonus.read(yaml("levelBonuses:\n  attack_speed: -2\n  stat_cdr: {from: 0, to: 20, every: 5}\n  stat_energy: {from: 1}\n"), problems);
        assertEquals(List.of("attack_speed", "stat_cdr"), List.copyOf(bonuses.keySet()));
        assertEquals(-2, bonuses.get("attack_speed").valueAt(7));
        assertEquals(1, problems.size());
        assertEquals(1, LevelBonus.validate(yaml("levelMessages:\n  21: {en: x}\n  5: {en: y}")).size());
    }
}
