package de.erethon.hecate.combat;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * The ultimate slot: every discipline's strongest skill sits on its own hotbar slot, shares a minimum
 * cooldown, and announces itself with an audible and visible windup before it fires.
 */
public final class UltimateConfig {

    private static final int WINDUP_MIN = 0, WINDUP_MAX = 40, WINDUP_DEFAULT = 10;
    private static final int COOLDOWN_MIN = 0, COOLDOWN_MAX = 600, COOLDOWN_DEFAULT = 60;
    private static final int RADIUS_MIN = 4, RADIUS_MAX = 96, RADIUS_DEFAULT = 32;

    private final int windupTicks;
    private final int cooldownSeconds;
    private final int telegraphRadius;
    private final boolean interruptOnHardCC;

    private UltimateConfig(int windupTicks, int cooldownSeconds, int telegraphRadius, boolean interruptOnHardCC) {
        this.windupTicks = windupTicks;
        this.cooldownSeconds = cooldownSeconds;
        this.telegraphRadius = telegraphRadius;
        this.interruptOnHardCC = interruptOnHardCC;
    }

    public static @NotNull UltimateConfig defaults() {
        return new UltimateConfig(WINDUP_DEFAULT, COOLDOWN_DEFAULT, RADIUS_DEFAULT, true);
    }

    public static @NotNull UltimateConfig load(@NotNull ConfigurationSection config) {
        return new UltimateConfig(
                Math.clamp(config.getInt("windupTicks", WINDUP_DEFAULT), WINDUP_MIN, WINDUP_MAX),
                Math.clamp(config.getInt("cooldownSeconds", COOLDOWN_DEFAULT), COOLDOWN_MIN, COOLDOWN_MAX),
                Math.clamp(config.getInt("telegraphRadius", RADIUS_DEFAULT), RADIUS_MIN, RADIUS_MAX),
                config.getBoolean("interruptOnHardCC", true));
    }

    public static @NotNull List<String> validate(@NotNull ConfigurationSection config) {
        List<String> errors = new ArrayList<>();
        wholeNumber(config, "windupTicks", WINDUP_MIN, WINDUP_MAX, errors);
        wholeNumber(config, "cooldownSeconds", COOLDOWN_MIN, COOLDOWN_MAX, errors);
        wholeNumber(config, "telegraphRadius", RADIUS_MIN, RADIUS_MAX, errors);
        if (config.contains("interruptOnHardCC") && !config.isBoolean("interruptOnHardCC")) {
            errors.add("interruptOnHardCC must be true or false.");
        }
        return errors;
    }

    static void wholeNumber(ConfigurationSection config, String path, int min, int max, List<String> errors) {
        if (!config.contains(path)) {
            errors.add("Missing '" + path + "'.");
            return;
        }
        Object raw = config.get(path);
        if (!(raw instanceof Number number) || number.doubleValue() != Math.rint(number.doubleValue())) {
            errors.add(path + " must be a whole number.");
            return;
        }
        if (number.doubleValue() < min || number.doubleValue() > max) {
            errors.add(path + " must be between " + min + " and " + max + ".");
        }
    }

    public int getWindupTicks() {
        return windupTicks;
    }

    public int getCooldownSeconds() {
        return cooldownSeconds;
    }

    public int getTelegraphRadius() {
        return telegraphRadius;
    }

    public boolean isInterruptOnHardCC() {
        return interruptOnHardCC;
    }
}
