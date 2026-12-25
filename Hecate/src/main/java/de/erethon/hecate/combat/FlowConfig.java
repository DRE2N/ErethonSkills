package de.erethon.hecate.combat;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * The flow section of plugins/Hecate/combat.yml: how forgiving and fluid skills and weapon hits feel.
 * Every value is optional, so files from before this section existed stay valid.
 */
public record FlowConfig(int inputBufferMillis, boolean swingCancel, int swingCancelGapTicks, int swingCancelWindowTicks) {

    private static final int BUFFER_MIN = 0, BUFFER_MAX = 500, BUFFER_DEFAULT = 250;
    private static final int GAP_MIN = 0, GAP_MAX = 200, GAP_DEFAULT = 40;
    private static final int WINDOW_MIN = 5, WINDOW_MAX = 60, WINDOW_DEFAULT = 20;

    public static @NotNull FlowConfig defaults() {
        return new FlowConfig(BUFFER_DEFAULT, true, GAP_DEFAULT, WINDOW_DEFAULT);
    }

    public static @NotNull FlowConfig load(@NotNull ConfigurationSection config) {
        return new FlowConfig(
                Math.clamp(config.getInt("inputBufferMillis", BUFFER_DEFAULT), BUFFER_MIN, BUFFER_MAX),
                config.getBoolean("swingCancel", true),
                Math.clamp(config.getInt("swingCancelGapTicks", GAP_DEFAULT), GAP_MIN, GAP_MAX),
                Math.clamp(config.getInt("swingCancelWindowTicks", WINDOW_DEFAULT), WINDOW_MIN, WINDOW_MAX));
    }

    public static @NotNull List<String> validate(@NotNull ConfigurationSection config) {
        List<String> errors = new ArrayList<>();
        optionalWholeNumber(config, "inputBufferMillis", BUFFER_MIN, BUFFER_MAX, errors);
        optionalWholeNumber(config, "swingCancelGapTicks", GAP_MIN, GAP_MAX, errors);
        optionalWholeNumber(config, "swingCancelWindowTicks", WINDOW_MIN, WINDOW_MAX, errors);
        if (config.contains("swingCancel") && !config.isBoolean("swingCancel")) {
            errors.add("swingCancel must be true or false.");
        }
        return errors;
    }

    private static void optionalWholeNumber(ConfigurationSection config, String path, int min, int max, List<String> errors) {
        if (config.contains(path)) {
            UltimateConfig.wholeNumber(config, path, min, max, errors);
        }
    }
}
