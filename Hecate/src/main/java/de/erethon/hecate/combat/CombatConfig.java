package de.erethon.hecate.combat;

import de.erethon.spellbook.combat.CombatFeel;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** plugins/Hecate/combat.yml: content tuning for dodge, ultimates, combat flow, PVP and feel, edited in Hermes. */
public record CombatConfig(@NotNull DodgeConfig dodge, @NotNull UltimateConfig ultimate, @NotNull FlowConfig flow,
                           @NotNull PvpConfig pvp, @NotNull CombatFeel feel) {

    public static @NotNull CombatConfig defaults() {
        return new CombatConfig(DodgeConfig.defaults(), UltimateConfig.defaults(), FlowConfig.defaults(), PvpConfig.defaults(),
                CombatFeel.DEFAULT);
    }

    public static @NotNull CombatConfig load(@NotNull ConfigurationSection config) {
        return new CombatConfig(DodgeConfig.load(section(config, "dodge")), UltimateConfig.load(section(config, "ultimate")),
                FlowConfig.load(section(config, "flow")), PvpConfig.load(section(config, "pvp")), FeelConfig.load(section(config, "feel")));
    }

    public static @NotNull List<String> validate(@NotNull ConfigurationSection config) {
        List<String> errors = new ArrayList<>();
        for (String section : List.of("dodge", "ultimate")) {
            if (!config.isConfigurationSection(section)) {
                errors.add("Missing section '" + section + "'.");
            }
        }
        if (config.isConfigurationSection("dodge")) {
            DodgeConfig.validate(section(config, "dodge")).forEach(problem -> errors.add("dodge: " + problem));
        }
        if (config.isConfigurationSection("ultimate")) {
            UltimateConfig.validate(section(config, "ultimate")).forEach(problem -> errors.add("ultimate: " + problem));
        }
        if (config.isConfigurationSection("flow")) {
            FlowConfig.validate(section(config, "flow")).forEach(problem -> errors.add("flow: " + problem));
        } else if (config.contains("flow")) {
            errors.add("'flow' must be a section.");
        }
        if (config.isConfigurationSection("pvp")) {
            PvpConfig.validate(section(config, "pvp")).forEach(problem -> errors.add("pvp: " + problem));
        } else if (config.contains("pvp")) {
            errors.add("'pvp' must be a section.");
        }
        if (config.isConfigurationSection("feel")) {
            FeelConfig.validate(section(config, "feel")).forEach(problem -> errors.add("feel: " + problem));
        } else if (config.contains("feel")) {
            errors.add("'feel' must be a section.");
        }
        return errors;
    }

    private static ConfigurationSection section(ConfigurationSection config, String path) {
        ConfigurationSection section = config.getConfigurationSection(path);
        return section != null ? section : new MemoryConfiguration();
    }
}
