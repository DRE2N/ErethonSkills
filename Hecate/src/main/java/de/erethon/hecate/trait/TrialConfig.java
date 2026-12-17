package de.erethon.hecate.trait;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * plugins/Hecate/trials.yml: the trials that unlock traits, edited in Hermes. The file only names them and tells
 * players where to go; a quest or event completes one with the action {@code trait_trial}.
 */
public record TrialConfig(@NotNull Map<String, Trial> trials) {

    /** The trait window has room for this many. */
    public static final int MAX_TRIALS = 6;
    public static final Pattern ID = Pattern.compile("[a-z0-9_]{1,80}");

    public record Trial(@NotNull String id, @NotNull String nameEn, @NotNull String nameDe,
                        @NotNull String hintEn, @NotNull String hintDe) {

        public @NotNull String name(boolean german) {
            return german && !nameDe.isBlank() ? nameDe : nameEn;
        }

        public @NotNull String hint(boolean german) {
            return german && !hintDe.isBlank() ? hintDe : hintEn;
        }
    }

    public static @NotNull TrialConfig defaults() {
        return new TrialConfig(Map.of());
    }

    public static @NotNull TrialConfig load(@NotNull ConfigurationSection config) {
        Map<String, Trial> trials = new LinkedHashMap<>();
        ConfigurationSection section = config.getConfigurationSection("trials");
        if (section != null) {
            for (String id : section.getKeys(false)) {
                if (!ID.matcher(id).matches() || trials.size() >= MAX_TRIALS) continue;
                trials.put(id, new Trial(id, section.getString(id + ".name.en", id), section.getString(id + ".name.de", ""),
                        section.getString(id + ".hint.en", ""), section.getString(id + ".hint.de", "")));
            }
        }
        return new TrialConfig(trials);
    }

    public static @NotNull List<String> validate(@NotNull ConfigurationSection config) {
        List<String> problems = new ArrayList<>();
        ConfigurationSection section = config.getConfigurationSection("trials");
        if (section == null || section.getKeys(false).isEmpty()) {
            problems.add("At least one trial is needed.");
            return problems;
        }
        if (section.getKeys(false).size() > MAX_TRIALS) {
            problems.add("The trait window shows at most " + MAX_TRIALS + " trials.");
        }
        for (String id : section.getKeys(false)) {
            String where = "trials." + id + ": ";
            if (!ID.matcher(id).matches()) {
                problems.add(where + "the id may only use a-z, 0-9 and _, up to 80 characters.");
            }
            if (!section.isConfigurationSection(id)) {
                problems.add(where + "must be a section.");
                continue;
            }
            if (section.getString(id + ".name.en", "").isBlank()) {
                problems.add(where + "needs an English name.");
            }
            if (section.getString(id + ".hint.en", "").isBlank()) {
                problems.add(where + "needs an English hint that tells players where to go.");
            }
        }
        return problems;
    }
}
