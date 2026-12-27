package de.erethon.hecate.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The numbers of a skill as the player has them right now. */
final class SkillValues {

    /** What a number stands for. It decides about the color and the symbol. */
    enum Kind {
        PLAIN(0xF1ECDD), PHYSICAL(0xF58A4B), MAGICAL(0xB99AF5), HEALING(0x6FD07C);

        final TextColor color;

        Kind(int color) {
            this.color = TextColor.color(color);
        }

        static Kind of(@Nullable String attribute) {
            if (attribute == null) return PLAIN;
            if (attribute.endsWith("advantage_physical")) return PHYSICAL;
            if (attribute.endsWith("advantage_magical")) return MAGICAL;
            return attribute.endsWith("healingpower") || attribute.endsWith("healing_power") ? HEALING : PLAIN;
        }
    }

    record Value(@NotNull String text, @NotNull Kind kind) {
    }

    private final ConfigurationSection skill;
    private final Map<String, String> calculated = new HashMap<>();
    private final Map<String, Kind> kinds = new HashMap<>();
    private final boolean players;
    private final boolean german;

    /**
     * @param names   what the skill calls its values, in the order of the values
     * @param players whether the player fights other players right now
     */
    SkillValues(ConfigurationSection skill, List<String> names, List<Component> values, boolean players, boolean german) {
        this.skill = skill;
        this.players = players;
        this.german = german;
        for (int index = 0; index < Math.min(names.size(), values.size()); index++) {
            if (values.get(index) instanceof TextComponent text) {
                calculated.put(names.get(index), text.content());
                for (Kind kind : Kind.values()) {
                    if (kind != Kind.PLAIN && kind.color.equals(text.color())) kinds.put(names.get(index), kind);
                }
            }
        }
    }

    boolean showsPlayers() {
        return players;
    }

    /** @return the value for the side, which is null for whatever the player fights right now. Unknown names stay visible. */
    Value value(@NotNull String name, @Nullable String side, @Nullable String format) {
        String source = name;
        String text = side == null ? calculated.get(name) : null;
        if (text == null) {
            boolean forPlayers = side == null ? players : side.equals("players");
            SkillText.Coefficient coefficient = SkillText.coefficient(skill, forPlayers ? "players" : "entities", name);
            if (coefficient != null) {
                source = coefficient.path();
                text = calculated.get(source);
            }
        }
        if (text == null) {
            source = "tooltip." + name;
            text = calculated.get(source);
        }
        if (text == null && skill.isSet(name)) text = String.valueOf(skill.get(name));
        if (text == null) return new Value("{" + name + "}", Kind.PLAIN);
        Kind kind = source.startsWith("coefficients.") ? Kind.of(source) : kinds.getOrDefault(source, Kind.PLAIN);
        return new Value(format(text, format), kind);
    }

    private String format(String text, @Nullable String format) {
        double number;
        try {
            number = Double.parseDouble(text);
        } catch (NumberFormatException notANumber) {
            return text;
        }
        if (format == null) return number(number, german);
        return switch (format) {
            case "percent" -> percent(number, german);
            case "more" -> percent(number - 1, german);
            case "bonus" -> "+" + percent(number - 1, german);
            case "seconds" -> number(number / 20, german);
            default -> number(number, german);
        };
    }

    /** Large numbers are whole, small ones keep what matters. */
    static String number(double value, boolean german) {
        String pattern = Math.abs(value) >= 20 ? "#,##0" : Math.abs(value) >= 1 ? "0.#" : "0.##";
        return new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(german ? Locale.GERMANY : Locale.US)).format(value);
    }

    static String percent(double share, boolean german) {
        return Math.round(share * 100) + (german ? "\u00a0%" : "%");
    }
}
