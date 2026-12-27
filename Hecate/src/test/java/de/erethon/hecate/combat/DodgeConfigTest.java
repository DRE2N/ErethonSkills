package de.erethon.hecate.combat;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.*;

class DodgeConfigTest {

    private static ConfigurationSection bundled() {
        return YamlConfiguration.loadConfiguration(new InputStreamReader(
                Objects.requireNonNull(DodgeConfigTest.class.getResourceAsStream("/combat.yml")), StandardCharsets.UTF_8)).getConfigurationSection("dodge");
    }

    @Test
    void bundledDefaultsAreValid() {
        assertEquals(List.of(), DodgeConfig.validate(bundled()));
        DodgeConfig config = DodgeConfig.load(bundled());
        assertEquals(DodgeConfig.Key.STRAFE, config.getKey());
        assertEquals(50, config.getCost());
    }

    @Test
    void dodgingBackIsOnUnlessTurnedOff() {
        ConfigurationSection yaml = bundled();
        yaml.set("back", null);
        assertEquals(List.of(), DodgeConfig.validate(yaml));
        assertTrue(DodgeConfig.load(yaml).isBack());
        yaml.set("back", false);
        assertFalse(DodgeConfig.load(yaml).isBack());
        yaml.set("back", "maybe");
        assertEquals(1, DodgeConfig.validate(yaml).size());
    }

    @Test
    void explicitSneakStillWorks() {
        ConfigurationSection yaml = bundled();
        yaml.set("key", "SNEAK");
        assertEquals(DodgeConfig.Key.SNEAK, DodgeConfig.load(yaml).getKey());
    }

    @Test
    void sneakPlusDirectionIsAValidDefault() {
        ConfigurationSection yaml = bundled();
        yaml.set("key", "SNEAK_DIRECTION");
        assertEquals(List.of(), DodgeConfig.validate(yaml));
        assertEquals(DodgeConfig.Key.SNEAK_DIRECTION, DodgeConfig.load(yaml).getKey());
    }

    @Test
    void brokenValuesAreReportedAndClamped() {
        ConfigurationSection yaml = bundled();
        yaml.set("key", "JUMP");
        yaml.set("cost", 500);
        yaml.set("evadeTicks", 2.5);
        List<String> problems = DodgeConfig.validate(yaml);
        assertEquals(3, problems.size(), problems.toString());
        DodgeConfig config = DodgeConfig.load(yaml);
        assertEquals(DodgeConfig.Key.STRAFE, config.getKey());
        assertEquals(config.getMaxEndurance(), config.getCost());
    }

    @Test
    void doubleTapSpendsEnduranceAndOpensEvadeWindow() {
        DodgeConfig config = DodgeConfig.defaults();
        DodgeState state = new DodgeState();
        state.reset(config);
        assertFalse(state.press(DodgeState.Tap.LEFT, 1000, config));
        assertFalse(state.press(DodgeState.Tap.LEFT, 1400, config), "too slow");
        assertTrue(state.press(DodgeState.Tap.LEFT, 1600, config));
        assertFalse(state.press(DodgeState.Tap.LEFT, 1700, config), "a double tap is consumed");

        assertTrue(state.canDodge(100, config));
        state.dodge(100, config);
        assertTrue(state.isEvading(111));
        assertFalse(state.isEvading(112));
        assertTrue(state.evade());
        assertFalse(state.evade(), "one cue per dodge");
        assertFalse(state.canDodge(104, config), "cooldown");
        assertTrue(state.canDodge(108, config));
        state.dodge(108, config);
        assertTrue(state.evade(), "a new dodge has its own cue");
        assertFalse(state.canDodge(200, config), "out of endurance");
        for (int i = 0; i < 167; i++) state.tick(config);
        assertTrue(state.canDodge(300, config));
    }

    @Test
    void playersChooseTheirControlsButNotTheStrength() {
        DodgeConfig server = DodgeConfig.defaults();
        assertSame(server, server.with(CombatPreferences.DEFAULT));

        DodgeConfig own = server.with(new CombatPreferences(DodgeConfig.Key.SNEAK, false, 450, true));
        assertEquals(DodgeConfig.Key.SNEAK, own.getKey());
        assertFalse(own.isBack());
        assertEquals(450, own.getDoubleTapMillis());
        assertEquals(server.getCost(), own.getCost());
        assertEquals(server.getEvadeTicks(), own.getEvadeTicks());
        assertEquals(server.getStrength(), own.getStrength());
        assertEquals(300, server.getDoubleTapMillis(), "the server keeps its own value");
    }

    @Test
    void theServerCannotTurnTheKeyOff() {
        ConfigurationSection yaml = bundled();
        yaml.set("key", "NONE");
        assertEquals(1, DodgeConfig.validate(yaml).size());
        assertEquals(DodgeConfig.Key.STRAFE, DodgeConfig.load(yaml).getKey());
    }
}
