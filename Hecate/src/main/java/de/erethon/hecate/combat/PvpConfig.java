package de.erethon.hecate.combat;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * The pvp section of plugins/Hecate/combat.yml.
 * The value is optional, so files from before this section existed stay valid.
 *
 * @param damageMultiplier what all damage of a player to another player is multiplied with, and the healing of players who fight each other
 */
public record PvpConfig(double damageMultiplier) {

    private static final double MULTIPLIER_MIN = 0.1, MULTIPLIER_MAX = 2, MULTIPLIER_DEFAULT = 0.6;

    public static @NotNull PvpConfig defaults() {
        return new PvpConfig(MULTIPLIER_DEFAULT);
    }

    public static @NotNull PvpConfig load(@NotNull ConfigurationSection config) {
        return new PvpConfig(Math.clamp(config.getDouble("damageMultiplier", MULTIPLIER_DEFAULT), MULTIPLIER_MIN, MULTIPLIER_MAX));
    }

    public static @NotNull List<String> validate(@NotNull ConfigurationSection config) {
        List<String> errors = new ArrayList<>();
        if (!config.contains("damageMultiplier")) return errors;
        if (!(config.get("damageMultiplier") instanceof Number number) || !Double.isFinite(number.doubleValue())) {
            errors.add("damageMultiplier must be a number.");
        } else if (number.doubleValue() < MULTIPLIER_MIN || number.doubleValue() > MULTIPLIER_MAX) {
            errors.add("damageMultiplier must be between 0.1 and 2.");
        }
        return errors;
    }
}
