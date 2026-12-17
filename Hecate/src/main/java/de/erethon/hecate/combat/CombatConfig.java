package de.erethon.hecate.combat;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.MemoryConfiguration;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/** plugins/Hecate/combat.yml: content tuning for dodge and ultimates, edited in Hermes. */
public record CombatConfig(@NotNull DodgeConfig dodge, @NotNull UltimateConfig ultimate) {

    public static @NotNull CombatConfig defaults() {
        return new CombatConfig(DodgeConfig.defaults(), UltimateConfig.defaults());
    }

    public static @NotNull CombatConfig load(@NotNull ConfigurationSection config) {
        return new CombatConfig(DodgeConfig.load(section(config, "dodge")), UltimateConfig.load(section(config, "ultimate")));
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
        return errors;
    }

    private static ConfigurationSection section(ConfigurationSection config, String path) {
        ConfigurationSection section = config.getConfigurationSection(path);
        return section != null ? section : new MemoryConfiguration();
    }
}
