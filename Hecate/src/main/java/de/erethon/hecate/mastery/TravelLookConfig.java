package de.erethon.hecate.mastery;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Horse;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * plugins/Hecate/travelLooks.yml: how a mastery horse looks and what trails behind a glide or ride, edited in
 * Hermes. Looks never change speed or anything else. Quests and the chronicle hand them out with the action
 * {@code travel_look}.
 */
public record TravelLookConfig(@NotNull Map<String, Look> looks) {

    public static final Pattern ID = Pattern.compile("[a-z0-9_]{1,80}");
    /** Particles that need no extra data, or only a colour, and stay small. */
    public static final List<String> PARTICLES = List.of("DUST", "CLOUD", "SNOWFLAKE", "END_ROD", "ENCHANT", "FLAME",
            "SMALL_FLAME", "SOUL_FIRE_FLAME", "SOUL", "WAX_ON", "WAX_OFF", "GLOW", "ELECTRIC_SPARK", "HAPPY_VILLAGER",
            "NOTE", "CHERRY_LEAVES", "SPORE_BLOSSOM_AIR", "WITCH");
    private static final Pattern COLOR = Pattern.compile("#[0-9a-fA-F]{6}");

    public enum Kind { HORSE, TRAIL }

    public record Look(@NotNull String id, @NotNull Kind kind, @NotNull MasteryConfig.Text name, boolean free,
                       @NotNull Horse.Color horseColor, @NotNull Horse.Style horseStyle, @Nullable Material armor,
                       @NotNull Particle particle, @NotNull Color color) {
    }

    public static @NotNull TravelLookConfig defaults() {
        return new TravelLookConfig(Map.of());
    }

    public static @NotNull TravelLookConfig load(@NotNull ConfigurationSection config) {
        Map<String, Look> looks = new LinkedHashMap<>();
        ConfigurationSection section = config.getConfigurationSection("looks");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                ConfigurationSection s = section.getConfigurationSection(id);
                if (s == null || !problems(id, s).isEmpty()) continue;
                looks.put(id, new Look(id, Kind.valueOf(upper(s, "kind", "HORSE")),
                        MasteryConfig.Text.load(s.getConfigurationSection("name"), id), s.getBoolean("free", false),
                        Horse.Color.valueOf(upper(s, "color", "BROWN")), Horse.Style.valueOf(upper(s, "style", "NONE")),
                        Material.matchMaterial(s.getString("armor", "")),
                        Particle.valueOf(upper(s, "particle", "CLOUD")),
                        Color.fromRGB(Integer.parseInt(s.getString("dustColor", "#ffffff").substring(1), 16))));
            }
        }
        return new TravelLookConfig(looks);
    }

    public static @NotNull List<String> validate(@NotNull ConfigurationSection config) {
        List<String> problems = new ArrayList<>();
        ConfigurationSection section = config.getConfigurationSection("looks");
        if (section == null) {
            problems.add("looks must be a section.");
            return problems;
        }
        for (String id : section.getKeys(false)) {
            ConfigurationSection s = section.getConfigurationSection(id);
            if (s == null) {
                problems.add("looks." + id + ": must be a section.");
            } else {
                problems.addAll(problems(id, s));
            }
        }
        return problems;
    }

    private static List<String> problems(String id, ConfigurationSection s) {
        List<String> problems = new ArrayList<>();
        String where = "looks." + id + ": ";
        if (!ID.matcher(id).matches()) {
            problems.add(where + "the id may only use a-z, 0-9 and _, up to 80 characters.");
        }
        if (s.getString("name.en", "").isBlank()) {
            problems.add(where + "needs an English name.");
        }
        String kind = upper(s, "kind", "");
        if (kind.equals("HORSE")) {
            if (!names(Horse.Color.values()).contains(upper(s, "color", "BROWN"))) {
                problems.add(where + "unknown horse colour.");
            }
            if (!names(Horse.Style.values()).contains(upper(s, "style", "NONE"))) {
                problems.add(where + "unknown horse markings.");
            }
            String armor = s.getString("armor", "");
            if (!armor.isBlank() && (Material.matchMaterial(armor) == null
                    || !armor.toUpperCase(Locale.ROOT).endsWith("_HORSE_ARMOR"))) {
                problems.add(where + "armor must be a horse armour item or empty.");
            }
        } else if (kind.equals("TRAIL")) {
            if (!PARTICLES.contains(upper(s, "particle", "CLOUD"))) {
                problems.add(where + "this particle cannot be used as a trail.");
            }
        } else {
            problems.add(where + "kind must be HORSE or TRAIL.");
        }
        if (!COLOR.matcher(s.getString("dustColor", "#ffffff")).matches()) {
            problems.add(where + "dustColor must look like #ffcc00.");
        }
        return problems;
    }

    private static List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }

    private static String upper(ConfigurationSection section, String key, String fallback) {
        return section.getString(key, fallback).toUpperCase(Locale.ROOT);
    }
}
