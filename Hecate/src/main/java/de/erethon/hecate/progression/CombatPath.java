package de.erethon.hecate.progression;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * The order in which dungeons open on a server that only has combat, and what players may unlock on the way.
 *
 * @param enabled  whether anything is locked at all
 * @param starters the disciplines that are open from the start
 * @param healers  the disciplines that can use the equipment for healing
 */
public record CombatPath(boolean enabled, @NotNull Set<String> starters, @NotNull Set<String> healers, @NotNull List<Step> steps) {

    public static final CombatPath OPEN = new CombatPath(false, Set.of(), Set.of(), List.of());

    private static final List<String> STARTERS = List.of("WarriorVanguard", "PaladinGuardian", "WarlockCutthroat");
    private static final List<String> HEALERS = List.of("PaladinGuardian", "PaladinInquisitor", "PaladinHierophant");
    private static final List<Step> STEPS = List.of(new Step("buried_halls", 0, 1, 0), new Step("brood_nest", 0, 1, 1),
            new Step("rotterswall_crypt", 0, 1, 1), new Step("gilded_temple", 0, 1, 1), new Step("twice_born", 0, 1, 0),
            new Step("buried_halls", 1, 1, 0));

    /**
     * Something to win.
     *
     * @param level       the difficulty. Only steps on the normal one, 0, open the next dungeon. The others are extras.
     * @param disciplines how many disciplines the player may unlock for it
     * @param gear        how many sets of equipment the player may unlock for it
     */
    public record Step(@NotNull String dungeon, int level, int disciplines, int gear) {
        public @NotNull String id() {
            return dungeon + ":" + level;
        }
    }

    public static @NotNull CombatPath read(@Nullable ConfigurationSection section, @NotNull String starter, @NotNull Consumer<String> problems) {
        if (section != null && !section.getBoolean("enabled", true)) return OPEN;
        // New players must be able to keep what they start with
        Set<String> starters = new HashSet<>(strings(section, "starters", STARTERS));
        if (!starter.isEmpty()) starters.add(starter);
        List<Step> steps = section != null && section.isList("path") ? steps(section.getMapList("path"), problems) : STEPS;
        return new CombatPath(true, Set.copyOf(starters), Set.copyOf(strings(section, "healers", HEALERS)), steps);
    }

    private static List<String> strings(ConfigurationSection section, String key, List<String> usual) {
        return section != null && section.isList(key) ? section.getStringList(key) : usual;
    }

    private static List<Step> steps(List<Map<?, ?>> configured, Consumer<String> problems) {
        List<Step> steps = new ArrayList<>();
        Set<String> known = new HashSet<>();
        for (Map<?, ?> entry : configured) {
            Step step = entry.get("dungeon") instanceof String dungeon
                    ? new Step(dungeon, number(entry, "level"), number(entry, "disciplines"), number(entry, "gear")) : null;
            if (step == null || step.level < 0 || step.disciplines < 0 || step.gear < 0 || !known.add(step.id())) {
                problems.accept("combatAlpha.progression.path has an entry that is wrong or there twice: " + entry);
                continue;
            }
            steps.add(step);
        }
        return List.copyOf(steps);
    }

    /** @return 0 if it is missing, -1 if it is not a number */
    private static int number(Map<?, ?> entry, String key) {
        Object value = entry.get(key);
        return value == null ? 0 : value instanceof Integer number ? number : -1;
    }

    /** @return the dungeon to win before this one opens, or null if it is open */
    public @Nullable String missing(@NotNull Collection<String> done, @NotNull String dungeon) {
        if (!enabled || steps.stream().noneMatch(step -> step.level == 0 && step.dungeon.equals(dungeon))) return null;
        for (Step step : steps) {
            if (step.level > 0) continue;
            if (step.dungeon.equals(dungeon)) return null;
            if (!done.contains(step.id())) return step.dungeon;
        }
        return null;
    }

    /** @return the steps that a win completes. None if the player has only helped others with a dungeon that is not open for them. */
    public @NotNull List<Step> completed(@NotNull Collection<String> done, @NotNull String dungeon, int level) {
        if (!enabled || missing(done, dungeon) != null) return List.of();
        return steps.stream().filter(step -> step.dungeon.equals(dungeon) && step.level <= level && !done.contains(step.id())).toList();
    }

    /** @return the next step, or null at the end of the path */
    public @Nullable Step next(@NotNull Collection<String> done) {
        return steps.stream().filter(step -> !done.contains(step.id())).findFirst().orElse(null);
    }
}
