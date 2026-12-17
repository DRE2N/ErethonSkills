package de.erethon.hecate.mastery;

import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * plugins/Hecate/masteries.yml: account-wide movement masteries, edited in Hermes.
 * <p>
 * Character XP earned at the level cap flows into the mastery track of the world the player is in.
 * Every {@code xpPerPoint} XP gives one mastery point for that track; masteries cost points of their own track.
 * Each unlocked mastery grants the permission {@code hecate.mastery.<id>}, so quests, explorables and spells can
 * gate on it, and some masteries switch on a built-in movement effect.
 */
public record MasteryConfig(boolean enabled, long xpPerPoint, @NotNull String defaultTrack,
                            @NotNull Map<String, Track> tracks, @NotNull Map<String, Mastery> masteries,
                            @NotNull WindStep windStep, @NotNull Glider glider, @NotNull Mount mount) {

    public static final Pattern ID = Pattern.compile("[a-z0-9_]+");

    public enum Effect { NONE, WIND_STEP, GLIDER, MOUNT, LONG_BREATH, UPDRAFTS, GUST, FREE_FLIGHT, QUICK_WIND, SOFT_LANDING, WALL_LEAP, GALLOP, HIGH_LEAP, SAVED_BY_THE_SADDLE,
        GRAPPLE, GRAPPLE_SWING, SKY_HOOK, KEEN_EYE, WARDED, DEADWALKER,
        WYRM_1, WYRM_2, RAY_1, RAY_2, STRIDER_1, STRIDER_2, GEODE_1, GEODE_2 }

    public record Text(@NotNull String en, @NotNull String de) {
        public @NotNull String get(@NotNull Locale locale) {
            return locale.getLanguage().equals("de") && !de.isBlank() ? de : en;
        }

        static @NotNull Text load(@Nullable ConfigurationSection section, @NotNull String fallback) {
            if (section == null) {
                return new Text(fallback, "");
            }
            return new Text(section.getString("en", fallback), section.getString("de", ""));
        }
    }

    public record Track(@NotNull String id, @NotNull Text name, @NotNull List<String> worlds) {
    }

    public record Mastery(@NotNull String id, @NotNull Text name, @NotNull Text description, @NotNull Material icon,
                          @NotNull String track, int cost, @NotNull List<String> requires, @NotNull Effect effect,
                          @NotNull String permission, boolean hidden) {
    }

    /** Wind-charge double jump outside combat. */
    public record WindStep(int cooldownTicks, double forward, double lift) {
        static WindStep load(@Nullable ConfigurationSection s) {
            return s == null ? new WindStep(60, 0.6, 0.75) : new WindStep(
                    Math.max(0, s.getInt("cooldownTicks", 60)), s.getDouble("forward", 0.6), s.getDouble("lift", 0.75));
        }
    }

    /** Gliding needs no item: pressing jump in mid-air with enough air below opens the glide. Firework rockets never boost it. */
    public record Glider(int minHeight) {
        static Glider load(@Nullable ConfigurationSection s) {
            return new Glider(s == null ? 6 : Math.max(0, s.getInt("minHeight", 6)));
        }
    }

    /** A summoned horse, gone when the rider dismounts; slowed under fire and refused in blocked areas. */
    public record Mount(double speed, double jump, int slowSecondsOnHit, @NotNull List<String> blockedWorlds) {
        static Mount load(@Nullable ConfigurationSection s) {
            return s == null ? new Mount(0.3, 0.7, 3, List.of()) : new Mount(
                    s.getDouble("speed", 0.3), s.getDouble("jump", 0.7), Math.max(0, s.getInt("slowSecondsOnHit", 3)), s.getStringList("blockedWorlds"));
        }
    }

    public static @NotNull MasteryConfig defaults() {
        return new MasteryConfig(false, 2000, "default", Map.of(), Map.of(), WindStep.load(null), Glider.load(null), Mount.load(null));
    }

    public static @NotNull MasteryConfig load(@NotNull ConfigurationSection config) {
        Map<String, Track> tracks = new LinkedHashMap<>();
        ConfigurationSection trackSection = config.getConfigurationSection("tracks");
        if (trackSection != null) {
            for (String id : trackSection.getKeys(false)) {
                ConfigurationSection t = trackSection.getConfigurationSection(id);
                if (t != null) {
                    tracks.put(id, new Track(id, Text.load(t.getConfigurationSection("name"), id), t.getStringList("worlds")));
                }
            }
        }
        Map<String, Mastery> masteries = new LinkedHashMap<>();
        ConfigurationSection masterySection = config.getConfigurationSection("masteries");
        if (masterySection != null) {
            for (String id : masterySection.getKeys(false)) {
                ConfigurationSection m = masterySection.getConfigurationSection(id);
                if (m == null) {
                    continue;
                }
                Material icon = Material.matchMaterial(m.getString("icon", "FEATHER"));
                Effect effect;
                try {
                    effect = Effect.valueOf(m.getString("effect", "NONE").toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException e) {
                    effect = Effect.NONE;
                }
                masteries.put(id, new Mastery(id, Text.load(m.getConfigurationSection("name"), id),
                        Text.load(m.getConfigurationSection("description"), ""), icon == null ? Material.FEATHER : icon,
                        m.getString("track", ""), Math.max(0, m.getInt("cost", 1)), m.getStringList("requires"), effect,
                        m.getString("permission", ""), m.getBoolean("hidden", false)));
            }
        }
        return new MasteryConfig(config.getBoolean("enabled", false), Math.max(1, config.getLong("xpPerPoint", 2000)),
                config.getString("defaultTrack", tracks.isEmpty() ? "default" : tracks.keySet().iterator().next()),
                tracks, masteries, WindStep.load(config.getConfigurationSection("windStep")),
                Glider.load(config.getConfigurationSection("glider")), Mount.load(config.getConfigurationSection("mount")));
    }

    public @Nullable Track trackForWorld(@NotNull String world) {
        for (Track track : tracks.values()) {
            if (track.worlds().contains(world)) {
                return track;
            }
        }
        return tracks.get(defaultTrack);
    }

    public static @NotNull List<String> validate(@NotNull ConfigurationSection config) {
        List<String> problems = new ArrayList<>();
        if (!config.isBoolean("enabled")) {
            problems.add("enabled must be true or false.");
        }
        if (!config.isInt("xpPerPoint") && !config.isLong("xpPerPoint") || config.getLong("xpPerPoint") < 1) {
            problems.add("xpPerPoint must be a whole number of at least 1.");
        }
        ConfigurationSection tracks = config.getConfigurationSection("tracks");
        if (tracks == null || tracks.getKeys(false).isEmpty()) {
            problems.add("At least one track is needed.");
        }
        List<String> trackIds = tracks == null ? List.of() : new ArrayList<>(tracks.getKeys(false));
        List<String> claimedWorlds = new ArrayList<>();
        for (String id : trackIds) {
            if (!ID.matcher(id).matches()) {
                problems.add("Track id '" + id + "' may only use a-z, 0-9 and _.");
            }
            for (String world : tracks.getStringList(id + ".worlds")) {
                if (claimedWorlds.contains(world)) {
                    problems.add("World '" + world + "' belongs to more than one track.");
                }
                claimedWorlds.add(world);
            }
        }
        String defaultTrack = config.getString("defaultTrack", "");
        if (!trackIds.isEmpty() && !trackIds.contains(defaultTrack)) {
            problems.add("defaultTrack '" + defaultTrack + "' is not a track.");
        }
        ConfigurationSection masteries = config.getConfigurationSection("masteries");
        List<String> masteryIds = masteries == null ? List.of() : new ArrayList<>(masteries.getKeys(false));
        var companionEffects = java.util.EnumSet.noneOf(Effect.class);
        for (String id : masteryIds) {
            ConfigurationSection m = masteries.getConfigurationSection(id);
            String where = "masteries." + id + ": ";
            if (!ID.matcher(id).matches()) {
                problems.add(where + "the id may only use a-z, 0-9 and _.");
            }
            if (m == null) {
                problems.add(where + "must be a section.");
                continue;
            }
            if (!trackIds.contains(m.getString("track", ""))) {
                problems.add(where + "track '" + m.getString("track", "") + "' does not exist.");
            }
            if (!m.isInt("cost") || m.getInt("cost") < 0) {
                problems.add(where + "cost must be a whole number of at least 0.");
            }
            if (Material.matchMaterial(m.getString("icon", "FEATHER")) == null) {
                problems.add(where + "icon '" + m.getString("icon") + "' is not an item.");
            }
            try {
                Effect effect = Effect.valueOf(m.getString("effect", "NONE").toUpperCase(Locale.ROOT));
                Steed type = MountTraining.owner(effect);
                if (type != null) {
                    if (!companionEffects.add(effect)) problems.add(where + "duplicate mount effect " + effect + ".");
                    Effect parent = MountTraining.prerequisite(type, effect);
                    if (m.getStringList("requires").stream().noneMatch(key ->
                            parent.name().equalsIgnoreCase(masteries.getString(key + ".effect", "")))) {
                        problems.add(where + "must require the mastery with effect " + parent + ".");
                    }
                }
            } catch (IllegalArgumentException e) {
                problems.add(where + "unknown movement effect.");
            }
            for (String required : m.getStringList("requires")) {
                if (!masteryIds.contains(required)) {
                    problems.add(where + "requires unknown mastery '" + required + "'.");
                } else if (required.equals(id)) {
                    problems.add(where + "cannot require itself.");
                }
            }
            if (m.contains("hidden") && !m.isBoolean("hidden")) {
                problems.add(where + "hidden must be true or false.");
            }
            if (m.getString("name.en", "").isBlank()) {
                problems.add(where + "needs an English name.");
            }
        }
        // Remove reachable steps in waves. Any remainder depends on a cycle or a missing step.
        var remaining = new java.util.HashSet<>(masteryIds);
        var reachable = new java.util.HashSet<String>();
        while (remaining.removeIf(id -> {
            if (!reachable.containsAll(masteries.getStringList(id + ".requires"))) return false;
            reachable.add(id);
            return true;
        })) {
            // A prerequisite may be declared after its dependent.
        }
        if (!remaining.isEmpty()) problems.add("Unreachable mastery steps: " + String.join(", ", remaining));
        if (config.getDouble("windStep.lift", 0.75) < 0 || config.getDouble("windStep.lift", 0.75) > 3) {
            problems.add("windStep.lift must be between 0 and 3.");
        }
        if (config.getDouble("mount.speed", 0.3) <= 0 || config.getDouble("mount.speed", 0.3) > 1.5) {
            problems.add("mount.speed must be above 0 and at most 1.5.");
        }
        return problems;
    }
}
