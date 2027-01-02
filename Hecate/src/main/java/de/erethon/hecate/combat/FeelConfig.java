package de.erethon.hecate.combat;

import de.erethon.spellbook.combat.CombatFeel;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.List;

/**
 * The feel section of plugins/Hecate/combat.yml: what hits and melee skills share, see {@link CombatFeel}.
 * Every value is optional, so files from before this section existed stay valid.
 */
public final class FeelConfig {

    private static final double STEP_MAX = 3, TURN_MAX = 45;
    private static final int REWIND_MAX = 300, HOLDS_MAX = 20;

    private FeelConfig() {
    }

    public static @NotNull CombatFeel load(@NotNull ConfigurationSection config) {
        CombatFeel usual = CombatFeel.DEFAULT;
        return new CombatFeel(
                config.getBoolean("hitStop", usual.hitStop()),
                config.getBoolean("slowMotion", usual.slowMotion()),
                config.getBoolean("confirmSounds", usual.confirmSounds()),
                Math.clamp(config.getDouble("aimStep", usual.aimStep()), 0, STEP_MAX),
                Math.clamp(config.getDouble("aimTurnDegrees", usual.aimTurnDegrees()), 0, TURN_MAX),
                Math.clamp(config.getInt("rewindMillis", usual.rewindMillis()), 0, REWIND_MAX),
                Math.clamp(config.getDouble("windupDodgeCost", usual.windupDodgeCost()), 0, 1),
                Math.clamp(config.getDouble("finisherBonus", usual.finisherBonus()), 0, 1),
                Math.clamp(config.getDouble("finisherBonusPlayers", usual.finisherBonusPlayers()), 0, 1),
                Math.clamp(config.getInt("airHolds", usual.airHolds()), 0, HOLDS_MAX),
                Math.clamp(config.getInt("airHoldsPlayers", usual.airHoldsPlayers()), 0, HOLDS_MAX));
    }

    public static @NotNull List<String> validate(@NotNull ConfigurationSection config) {
        List<String> errors = new ArrayList<>();
        for (String path : List.of("hitStop", "slowMotion", "confirmSounds")) {
            if (config.contains(path) && !config.isBoolean(path)) errors.add(path + " must be true or false.");
        }
        number(config, "aimStep", STEP_MAX, errors);
        number(config, "aimTurnDegrees", TURN_MAX, errors);
        number(config, "windupDodgeCost", 1, errors);
        number(config, "finisherBonus", 1, errors);
        number(config, "finisherBonusPlayers", 1, errors);
        for (String path : List.of("airHolds", "airHoldsPlayers")) {
            if (config.contains(path)) UltimateConfig.wholeNumber(config, path, 0, HOLDS_MAX, errors);
        }
        if (config.contains("rewindMillis")) UltimateConfig.wholeNumber(config, "rewindMillis", 0, REWIND_MAX, errors);
        return errors;
    }

    private static void number(ConfigurationSection config, String path, double max, List<String> errors) {
        if (!config.contains(path)) return;
        if (!(config.get(path) instanceof Number number)) {
            errors.add(path + " must be a number.");
        } else if (!(number.doubleValue() >= 0 && number.doubleValue() <= max)) {
            errors.add(path + " must be between 0 and " + (max == Math.rint(max) ? String.valueOf((long) max) : String.valueOf(max)) + ".");
        }
    }
}
