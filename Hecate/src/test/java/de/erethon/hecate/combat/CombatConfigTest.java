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
        assertEquals(FlowConfig.defaults(), config.flow());
    }

    @Test
    void filesWithoutFlowSettingsStayValid() throws Exception {
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(new InputStreamReader(
                CombatConfigTest.class.getResourceAsStream("/combat.yml"), StandardCharsets.UTF_8));
        yaml.set("flow", null);
        assertEquals(List.of(), CombatConfig.validate(yaml));
        assertEquals(FlowConfig.defaults(), CombatConfig.load(yaml).flow());
        yaml.set("flow.inputBufferMillis", 100);
        assertEquals(List.of(), CombatConfig.validate(yaml));
        assertEquals(new FlowConfig(100, true, 40, 20), CombatConfig.load(yaml).flow());
    }

    @Test
    void reportsBadFlowValues() throws Exception {
        YamlConfiguration yaml = new YamlConfiguration();
        yaml.loadFromString("flow:\n  inputBufferMillis: 900\n  swingCancel: maybe\n  swingCancelGapTicks: 1.5\n");
        List<String> errors = CombatConfig.validate(yaml);
        assertTrue(errors.contains("flow: inputBufferMillis must be between 0 and 500."), errors.toString());
        assertTrue(errors.contains("flow: swingCancel must be true or false."), errors.toString());
        assertTrue(errors.contains("flow: swingCancelGapTicks must be a whole number."), errors.toString());
        assertEquals(500, CombatConfig.load(yaml).flow().inputBufferMillis());
        yaml.set("flow", 3);
        assertTrue(CombatConfig.validate(yaml).contains("'flow' must be a section."));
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
