package de.erethon.hecate.trait;

import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What an account has reached with traits: completed trials and unlocked traits per discipline, and which trait
 * each character uses. The first option of a slot is always free, every other one takes a completed trial.
 */
public final class TraitProfile {

    private final Map<String, Set<String>> trials = new HashMap<>();
    private final Map<String, Set<String>> unlocked = new HashMap<>();
    private final Map<String, String> chosen = new HashMap<>();

    /** @return false if this trial already counted for the discipline */
    public boolean complete(@NotNull String discipline, @NotNull String trial) {
        return trials.computeIfAbsent(discipline, key -> new LinkedHashSet<>()).add(trial);
    }

    public boolean hasCompleted(@NotNull String discipline, @NotNull String trial) {
        return trials.getOrDefault(discipline, Set.of()).contains(trial);
    }

    public int completed(@NotNull String discipline) {
        return trials.getOrDefault(discipline, Set.of()).size();
    }

    /** Completed trials that have not paid for a trait yet. */
    public int available(@NotNull String discipline) {
        return Math.max(0, completed(discipline) - unlocked.getOrDefault(discipline, Set.of()).size());
    }

    /** @param options the options of the slot in their configured order */
    public boolean isUnlocked(@NotNull String discipline, @NotNull List<String> options, @NotNull String trait) {
        int index = options.indexOf(trait);
        return index == 0 || index > 0 && unlocked.getOrDefault(discipline, Set.of()).contains(trait);
    }

    /** @return false if it is already unlocked or no trial is left to pay with */
    public boolean unlock(@NotNull String discipline, @NotNull List<String> options, @NotNull String trait) {
        if (!options.contains(trait) || isUnlocked(discipline, options, trait) || available(discipline) < 1) return false;
        return unlocked.computeIfAbsent(discipline, key -> new LinkedHashSet<>()).add(trait);
    }

    /** @param scaledPvP keep the pick apart from the usual one, as every option is open there */
    public void choose(@NotNull UUID character, @NotNull String discipline, @NotNull TraitSlot slot,
                       @NotNull String trait, boolean scaledPvP) {
        chosen.put(key(character, discipline, slot, scaledPvP), trait);
    }

    /** The trait in use. An open slot is never empty: without a valid pick it is the free first option. */
    public @Nullable String chosen(@NotNull UUID character, @NotNull String discipline, @NotNull TraitSlot slot,
                                   @NotNull List<String> options, boolean scaledPvP) {
        if (options.isEmpty()) return null;
        if (scaledPvP) {
            String pick = chosen.get(key(character, discipline, slot, true));
            if (pick != null && options.contains(pick)) return pick;
        }
        String pick = chosen.get(key(character, discipline, slot, false));
        return pick != null && isUnlocked(discipline, options, pick) ? pick : options.getFirst();
    }

    private static String key(UUID character, String discipline, TraitSlot slot, boolean scaledPvP) {
        return character + "." + discipline + "." + slot.key() + (scaledPvP ? "_pvp" : "");
    }

    public static @NotNull TraitProfile load(@NotNull ConfigurationSection yaml) {
        TraitProfile profile = new TraitProfile();
        loadSets(yaml.getConfigurationSection("trials"), profile.trials);
        loadSets(yaml.getConfigurationSection("unlocked"), profile.unlocked);
        ConfigurationSection picks = yaml.getConfigurationSection("chosen");
        if (picks != null) {
            for (String path : picks.getKeys(true)) {
                if (picks.isString(path)) profile.chosen.put(path, picks.getString(path));
            }
        }
        return profile;
    }

    private static void loadSets(@Nullable ConfigurationSection section, Map<String, Set<String>> target) {
        if (section == null) return;
        for (String discipline : section.getKeys(false)) {
            target.put(discipline, new LinkedHashSet<>(section.getStringList(discipline)));
        }
    }

    public @NotNull YamlConfiguration save() {
        YamlConfiguration yaml = new YamlConfiguration();
        trials.forEach((discipline, ids) -> yaml.set("trials." + discipline, List.copyOf(ids)));
        unlocked.forEach((discipline, ids) -> yaml.set("unlocked." + discipline, List.copyOf(ids)));
        chosen.forEach((path, trait) -> yaml.set("chosen." + path, trait));
        return yaml;
    }
}
