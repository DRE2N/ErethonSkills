package de.erethon.hecate.combat;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The dodge section of plugins/Hecate/combat.yml: dodge and endurance in combat mode.
 * Edited by the content team in Hermes; {@link #validate} is shared with its validation.
 */
public final class DodgeConfig {

    /**
     * Which key is double-tapped to dodge. SNEAK_DIRECTION is a single press of sneak together with a direction.
     * NONE is only for players who turned it off, not for the configuration.
     */
    public enum Key { STRAFE, SNEAK, SPRINT, SNEAK_DIRECTION, NONE }

    enum Value {
        DOUBLE_TAP("doubleTapMillis", 300, 100, 600, false),
        MAX("endurance.max", 100, 10, 1000, false),
        REGEN("endurance.regenPerSecond", 6, 0, 100, true),
        COST("cost", 50, 1, 1000, false),
        EVADE("evadeTicks", 12, 1, 40, false),
        /** Skills that are dodges too cost no endurance, so they protect for a shorter time and not each time. */
        SKILL_EVADE("skill.evadeTicks", 6, 0, 40, false),
        SKILL_GAP("skill.gapTicks", 40, 0, 400, false),
        COOLDOWN("cooldownTicks", 8, 0, 100, false),
        STRENGTH("strength", 1.0, 0, 3, true),
        LIFT("lift", 0.2, 0, 1, true);

        final String path;
        final double fallback;
        final double min;
        final double max;
        final boolean decimal;

        Value(String path, double fallback, double min, double max, boolean decimal) {
            this.path = path;
            this.fallback = fallback;
            this.min = min;
            this.max = max;
            this.decimal = decimal;
        }
    }

    private final boolean enabled;
    private final Key key;
    private final boolean back;
    private final Map<Value, Double> values;

    private DodgeConfig(boolean enabled, Key key, boolean back, Map<Value, Double> values) {
        this.enabled = enabled;
        this.key = key;
        this.back = back;
        this.values = values;
    }

    public static @NotNull DodgeConfig defaults() {
        Map<Value, Double> values = new EnumMap<>(Value.class);
        for (Value value : Value.values()) {
            values.put(value, value.fallback);
        }
        return new DodgeConfig(true, Key.STRAFE, true, values);
    }

    /** Lenient: missing or broken values fall back to defaults, out-of-range ones are clamped. */
    public static @NotNull DodgeConfig load(@NotNull ConfigurationSection config) {
        Map<Value, Double> values = new EnumMap<>(Value.class);
        for (Value value : Value.values()) {
            double raw = config.getDouble(value.path, value.fallback);
            if (!Double.isFinite(raw)) {
                raw = value.fallback;
            }
            values.put(value, Math.clamp(raw, value.min, value.max));
        }
        values.put(Value.COST, Math.min(values.get(Value.COST), values.get(Value.MAX)));
        return new DodgeConfig(config.getBoolean("enabled", true), parseKey(config.getString("key")), config.getBoolean("back", true), values);
    }

    private static Key parseKey(String raw) {
        if (raw != null) {
            try {
                Key key = Key.valueOf(raw.trim().toUpperCase(Locale.ROOT));
                return key == Key.NONE ? Key.STRAFE : key;
            } catch (IllegalArgumentException ignored) {
            }
        }
        return Key.STRAFE;
    }

    public static @NotNull List<String> validate(@NotNull ConfigurationSection config) {
        List<String> errors = new ArrayList<>();
        if (config.contains("enabled") && !config.isBoolean("enabled")) {
            errors.add("enabled must be true or false.");
        }
        if (config.contains("back") && !config.isBoolean("back")) {
            errors.add("back must be true or false.");
        }
        String key = config.getString("key");
        if (key == null) {
            errors.add("Missing 'key'.");
        } else if (!key.equalsIgnoreCase("STRAFE") && !key.equalsIgnoreCase("SNEAK") && !key.equalsIgnoreCase("SPRINT")
                && !key.equalsIgnoreCase("SNEAK_DIRECTION")) {
            errors.add("key must be STRAFE, SNEAK, SPRINT or SNEAK_DIRECTION.");
        }
        for (Value value : Value.values()) {
            if (!config.contains(value.path)) {
                if (value == Value.SKILL_EVADE || value == Value.SKILL_GAP) continue;
                errors.add("Missing '" + value.path + "'.");
                continue;
            }
            Object raw = config.get(value.path);
            if (!(raw instanceof Number number) || (!value.decimal && number.doubleValue() != Math.rint(number.doubleValue()))) {
                errors.add(value.path + " must be " + (value.decimal ? "a number." : "a whole number."));
                continue;
            }
            double v = number.doubleValue();
            if (v < value.min || v > value.max) {
                errors.add(value.path + " must be between " + format(value.min, value.decimal) + " and " + format(value.max, value.decimal) + ".");
            }
        }
        if (config.get("cost") instanceof Number cost && config.get("endurance.max") instanceof Number max && cost.doubleValue() > max.doubleValue()) {
            errors.add("cost must not be higher than endurance.max.");
        }
        return errors;
    }

    private static String format(double value, boolean decimal) {
        return decimal ? String.format(Locale.ROOT, "%.2f", value) : String.valueOf((long) value);
    }

    /** The same dodge with the controls of one player. */
    public @NotNull DodgeConfig with(@NotNull CombatPreferences preferences) {
        if (preferences.dodgeKey() == null && preferences.dodgeBack() == null && preferences.doubleTapMillis() == 0) {
            return this;
        }
        Map<Value, Double> own = new EnumMap<>(values);
        if (preferences.doubleTapMillis() != 0) {
            own.put(Value.DOUBLE_TAP, Math.clamp((double) preferences.doubleTapMillis(), Value.DOUBLE_TAP.min, Value.DOUBLE_TAP.max));
        }
        return new DodgeConfig(enabled, preferences.dodgeKey() == null ? key : preferences.dodgeKey(),
                preferences.dodgeBack() == null ? back : preferences.dodgeBack(), own);
    }

    public boolean isEnabled() {
        return enabled;
    }

    public @NotNull Key getKey() {
        return key;
    }

    /** Whether double-tapping backwards dodges too. Only used with {@link Key#STRAFE}. */
    public boolean isBack() {
        return back;
    }

    public long getDoubleTapMillis() {
        return Math.round(values.get(Value.DOUBLE_TAP));
    }

    public double getMaxEndurance() {
        return values.get(Value.MAX);
    }

    public double getRegenPerSecond() {
        return values.get(Value.REGEN);
    }

    public int getSkillEvadeTicks() {
        return (int) Math.round(values.get(Value.SKILL_EVADE));
    }

    public int getSkillGapTicks() {
        return (int) Math.round(values.get(Value.SKILL_GAP));
    }

    public double getCost() {
        return values.get(Value.COST);
    }

    public int getEvadeTicks() {
        return (int) Math.round(values.get(Value.EVADE));
    }

    public int getCooldownTicks() {
        return (int) Math.round(values.get(Value.COOLDOWN));
    }

    public double getStrength() {
        return values.get(Value.STRENGTH);
    }

    public double getLift() {
        return values.get(Value.LIFT);
    }
}
