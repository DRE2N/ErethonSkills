package de.erethon.hecate.ui;

import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the file of a skill says about it: a few short sentences, and more sentences and details that are only shown on demand.
 * The texts have no formatting. {@code {name}} is a value of the skill, {@code **words**} are highlighted
 * and {@code _words_} name the mechanic that the sentences of the skill share.
 */
public record SkillText(@Nullable Text kind, @Nullable String reach, @NotNull List<String> german, @NotNull List<String> english,
                        @NotNull List<String> germanAdvanced, @NotNull List<String> englishAdvanced, @NotNull List<Detail> details) {

    public static final String SECTION = "tooltip";
    /** {name}, {name.players}, {name.creatures}, each also with :percent, :bonus, :more or :seconds */
    static final Pattern VALUE = Pattern.compile("\\{([A-Za-z0-9_.]+?)(?:\\.(players|creatures))?(?::(\\w+))?}");
    private static final Set<String> FORMATS = Set.of("percent", "bonus", "more", "seconds");
    private static final int MOST_PARAGRAPHS = 4;

    public record Text(@NotNull String german, @NotNull String english) {
        String get(boolean inGerman) {
            return inGerman ? german : english;
        }
    }

    /** Either a label with a value, or the name of a coefficient that is shown for creatures and players. */
    public record Detail(@Nullable String scaling, @Nullable Text label, @Nullable Text value) {
    }

    public static @Nullable SkillText read(@NotNull ConfigurationSection skill) {
        ConfigurationSection section = skill.getConfigurationSection(SECTION);
        if (section == null) return null;
        List<Detail> details = new ArrayList<>();
        for (Map<?, ?> row : section.getMapList("details")) {
            Object scaling = row.get("scaling");
            details.add(new Detail(scaling == null ? null : scaling.toString(), text(row.get("label")), text(row.get("value"))));
        }
        List<String> german = paragraphs(section, "text", "de");
        List<String> english = paragraphs(section, "text", "en");
        List<String> germanAdvanced = paragraphs(section, "advanced", "de");
        List<String> englishAdvanced = paragraphs(section, "advanced", "en");
        if (german.isEmpty() && english.isEmpty()) return null;
        ConfigurationSection kind = section.getConfigurationSection("kind");
        return new SkillText(kind == null ? null : text(kind.getValues(false)), section.getString("reach"),
                german.isEmpty() ? english : german, english.isEmpty() ? german : english,
                germanAdvanced.isEmpty() ? englishAdvanced : germanAdvanced, englishAdvanced.isEmpty() ? germanAdvanced : englishAdvanced, List.copyOf(details));
    }

    private static List<String> paragraphs(ConfigurationSection section, String part, String language) {
        return section.getStringList(part + "." + language).stream().map(paragraph -> paragraph.replaceAll("\\s*\n\\s*", " ").strip())
                .filter(paragraph -> !paragraph.isEmpty()).toList();
    }

    List<String> paragraphs(boolean inGerman) {
        return inGerman ? german : english;
    }

    /** What the player only reads after asking for details. */
    List<String> advanced(boolean inGerman) {
        return inGerman ? germanAdvanced : englishAdvanced;
    }

    private static @Nullable Text text(@Nullable Object value) {
        if (value == null) return null;
        if (!(value instanceof Map<?, ?> languages)) return new Text(value.toString(), value.toString());
        Object german = languages.get("de");
        Object english = languages.get("en");
        if (german == null && english == null) return null;
        return new Text(String.valueOf(german == null ? english : german), String.valueOf(english == null ? german : english));
    }

    /** @return what the author has to change, in plain words */
    public static @NotNull List<String> validate(@NotNull ConfigurationSection skill) {
        List<String> problems = new ArrayList<>();
        if (!skill.contains(SECTION)) return problems;
        SkillText text = read(skill);
        if (text == null) return List.of("The tooltip needs a short text.");
        ConfigurationSection section = skill.getConfigurationSection(SECTION);
        for (String language : List.of("en", "de")) {
            List<String> paragraphs = paragraphs(section, "text", language);
            String name = language.equals("en") ? "English" : "German";
            if (paragraphs.isEmpty()) problems.add("The " + name + " short text is missing.");
            if (paragraphs.size() > MOST_PARAGRAPHS) problems.add("The " + name + " short text has more than " + MOST_PARAGRAPHS + " paragraphs. Move some of it to the advanced text.");
            if (paragraphs(section, "advanced", language).isEmpty() && !text.advanced(false).isEmpty()) problems.add("The " + name + " advanced text is missing.");
        }
        Set<String> known = knownValues(skill);
        if (text.reach() != null && !known.contains(text.reach())) problems.add("The reach '" + text.reach() + "' is not a value of this skill.");
        List<String> all = new ArrayList<>(text.german());
        all.addAll(text.english());
        all.addAll(text.germanAdvanced());
        all.addAll(text.englishAdvanced());
        for (int index = 0; index < text.details().size(); index++) {
            Detail detail = text.details().get(index);
            if (detail.scaling() != null) {
                if (coefficient(skill, "entities", detail.scaling()) == null && coefficient(skill, "players", detail.scaling()) == null) {
                    problems.add("Detail " + (index + 1) + ": '" + detail.scaling() + "' does not scale with a stat.");
                }
            } else if (detail.label() == null || detail.value() == null) {
                problems.add("Detail " + (index + 1) + " needs a name and a value.");
            } else {
                all.add(detail.value().german());
                all.add(detail.value().english());
            }
        }
        Set<String> reported = new HashSet<>();
        for (String line : all) {
            Matcher values = VALUE.matcher(line);
            while (values.find()) {
                String name = values.group(1);
                if (!known.contains(name) && reported.add(name)) problems.add("The value {" + name + "} does not exist for this skill.");
                if (values.group(3) != null && !FORMATS.contains(values.group(3)) && reported.add(values.group(3))) {
                    problems.add("'" + values.group(3) + "' is unknown. Use percent, bonus, more or seconds.");
                }
            }
        }
        return problems;
    }

    private static Set<String> knownValues(ConfigurationSection skill) {
        Set<String> known = new HashSet<>(skill.getKeys(false));
        known.add("cooldown");
        ConfigurationSection listed = skill.getConfigurationSection("availablePlaceholders");
        if (listed != null) {
            for (String index : listed.getKeys(false)) {
                String name = listed.getString(index, "");
                known.add(name);
                if (name.startsWith("tooltip.")) known.add(name.substring("tooltip.".length()));
            }
        }
        for (String side : List.of("players", "entities")) {
            ConfigurationSection coefficients = skill.getConfigurationSection("coefficients." + side);
            if (coefficients == null) continue;
            for (String key : coefficients.getKeys(false)) {
                known.add(coefficients.isConfigurationSection(key) ? key : shortName(key));
            }
        }
        return known;
    }

    /** Where a coefficient stands in the file and which stat it is for. */
    record Coefficient(@NotNull String path, @NotNull String attribute, double factor) {
    }

    /** @param name the name of the part of the skill, or "physical" and "magical" if the skill has only one part */
    static @Nullable Coefficient coefficient(@NotNull ConfigurationSection skill, @NotNull String side, @NotNull String name) {
        ConfigurationSection all = skill.getConfigurationSection("coefficients." + side);
        if (all == null) return null;
        ConfigurationSection part = all.getConfigurationSection(name);
        for (String attribute : part == null ? all.getKeys(false) : part.getKeys(false)) {
            if (part != null) return new Coefficient("coefficients." + side + "." + name + "." + attribute, attribute, part.getDouble(attribute));
            if (shortName(attribute).equals(name)) return new Coefficient("coefficients." + side + "." + attribute, attribute, all.getDouble(attribute));
        }
        return null;
    }

    private static String shortName(String attribute) {
        return attribute.substring(attribute.lastIndexOf('_') + 1);
    }
}
