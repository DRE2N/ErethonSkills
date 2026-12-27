package de.erethon.hecate.mastery;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MasteryConfigTest {

    private static final String BASE = """
            enabled: true
            defaultTrack: erethon
            tracks:
              erethon: { name: { en: Erethon }, worlds: [Erethon] }
            """;

    @Test
    void readsPlacesAndPouch() throws InvalidConfigurationException {
        YamlConfiguration yaml = yaml("""
                pouch:
                  xp: 5000
                  items: [{ item: "erethon:steel_ingot", amount: 2, chance: 0.5 }]
                places:
                  arvisburg:
                    name: { en: Arvisburg }
                    sources: ["exploration:arvisburg_city", "course:harbour:time"]
                """);
        assertEquals(List.of(), MasteryConfig.validate(yaml));
        MasteryConfig config = MasteryConfig.load(yaml);
        assertEquals(5000, config.pouch().xp());
        assertEquals(new MasteryConfig.PouchItem("erethon:steel_ingot", 2, 0.5), config.pouch().items().getFirst());
        assertEquals(2, config.places().get("arvisburg").sources().size());
    }

    @Test
    void worksWithoutThem() throws InvalidConfigurationException {
        assertEquals(List.of(), MasteryConfig.validate(yaml("")));
        assertTrue(MasteryConfig.load(yaml("")).pouch().items().isEmpty());
    }

    @Test
    void reportsUnknownAndRepeatedSources() throws InvalidConfigurationException {
        List<String> problems = MasteryConfig.validate(yaml("""
                places:
                  one: { name: { en: One }, sources: ["quest:a", "level:3"] }
                  two: { name: { en: Two }, sources: ["quest:a"] }
                """));
        assertEquals(2, problems.size(), problems.toString());
    }

    private static YamlConfiguration yaml(String extra) throws InvalidConfigurationException {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString(BASE + extra);
        return yaml;
    }
}
