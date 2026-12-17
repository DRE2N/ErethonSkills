package de.erethon.hecate.combat;

import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CombatConfigTest {

    @Test
    void bundledDefaultsAreValid() {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(
                CombatConfigTest.class.getResourceAsStream("/combat.yml"), StandardCharsets.UTF_8));
        assertEquals(List.of(), CombatConfig.validate(yaml));
        CombatConfig config = CombatConfig.load(yaml);
        assertEquals(10, config.ultimate().getWindupTicks());
        assertEquals(60, config.ultimate().getCooldownSeconds());
        assertEquals(50, config.dodge().getCost());
    }

    @Test
    void reportsMissingSectionsAndBadUltimateValues() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("ultimate:\n  windupTicks: 80\n  cooldownSeconds: 1.5\n  telegraphRadius: 32\n  interruptOnHardCC: maybe\n");
        List<String> errors = CombatConfig.validate(yaml);
        assertTrue(errors.contains("Missing section 'dodge'."), errors.toString());
        assertTrue(errors.contains("ultimate: windupTicks must be between 0 and 40."), errors.toString());
        assertTrue(errors.contains("ultimate: cooldownSeconds must be a whole number."), errors.toString());
        assertTrue(errors.contains("ultimate: interruptOnHardCC must be true or false."), errors.toString());
        assertEquals(40, CombatConfig.load(yaml).ultimate().getWindupTicks());
    }
}
