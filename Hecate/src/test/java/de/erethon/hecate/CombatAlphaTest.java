package de.erethon.hecate;

import de.erethon.hecate.progression.CombatPath;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CombatAlphaTest {

    private final List<String> problems = new ArrayList<>();

    private CombatAlpha read(String yaml) throws Exception {
        YamlConfiguration environment = new YamlConfiguration();
        environment.loadFromString(yaml);
        return CombatAlpha.read(environment, problems::add);
    }

    /** The usual server must not get any of the rules by accident. */
    @Test
    void everythingIsOffUnlessEnabled() throws Exception {
        assertEquals(CombatAlpha.OFF, read("dbUser: erethon"));
        assertEquals(CombatAlpha.OFF, read("combatAlpha: {level: 20, allTraits: true, gear: best}"));
    }

    @Test
    void readsTheRules() throws Exception {
        assertEquals(new CombatAlpha(true, 20, null, true, true, true, false, null, CombatPath.read(null, "", problems::add)), read("combatAlpha: {enabled: true}"));
        assertEquals(new CombatAlpha(true, 10, "WarriorVanguard", false, false, false, true, "iron", CombatPath.OPEN),
                read("combatAlpha: {enabled: true, level: 10, starter: WarriorVanguard, freeSwitching: false, allTraits: false, keepItems: false, loot: true, gear: iron, progression: {enabled: false}}"));
        assertEquals(List.of(), problems);
        assertEquals(20, read("combatAlpha: {enabled: true, level: 99}").level());
        assertEquals(1, problems.size());
    }

    @Test
    void readsThePath() throws Exception {
        CombatPath path = read("""
                combatAlpha:
                  enabled: true
                  starter: WarlockShadow
                  progression:
                    starters: [WarriorVanguard]
                    path:
                      - {dungeon: brood_nest, disciplines: 2}
                      - {dungeon: brood_nest, level: 1, gear: 1}
                      - {dungeon: brood_nest}
                      - {dungeon: twice_born, gear: many}
                """).path();
        assertEquals(Set.of("WarriorVanguard", "WarlockShadow"), path.starters());
        assertEquals(List.of(new CombatPath.Step("brood_nest", 0, 2, 0), new CombatPath.Step("brood_nest", 1, 0, 1)), path.steps());
        assertEquals(2, problems.size());
    }
}
