package de.erethon.hecate.progression;

import org.bukkit.configuration.ConfigurationSection;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What a discipline adds to an attribute at every level, as a curve from level 1 to the last one.
 *
 * @param from  the bonus at level 1
 * @param to    the bonus at the last level
 * @param bend  1 is a straight line, more rises late, less rises early
 * @param every the bonus only changes at levels that can be divided by this number, 1 for all of them
 */
public record LevelBonus(double from, double to, double bend, int every) {

    public static final String SECTION = "levelBonuses";

    public double valueAt(int level) {
        int last = LevelUtil.MAX_CHARACTER_LEVEL;
        int reached = Math.clamp(level, 1, last);
        double progress = every <= 1 ? (reached - 1) / (double) (last - 1) : Math.floorDiv(reached, every) / (double) Math.floorDiv(last, every);
        return from + (to - from) * Math.pow(progress, bend);
    }

    /** Reads the bonuses by attribute name and leaves out the ones with mistakes. */
    public static Map<String, LevelBonus> read(ConfigurationSection discipline, List<String> problems) {
        Map<String, LevelBonus> bonuses = new LinkedHashMap<>();
        if (!discipline.contains(SECTION)) return bonuses;
        ConfigurationSection section = discipline.getConfigurationSection(SECTION);
        if (section == null) {
            problems.add(SECTION + " must be a list of attributes.");
            return bonuses;
        }
        for (String attribute : section.getKeys(false)) {
            String path = SECTION + "." + attribute;
            // A single number is a bonus that never changes.
            if (section.isDouble(attribute) || section.isInt(attribute)) {
                bonuses.put(attribute, new LevelBonus(section.getDouble(attribute), section.getDouble(attribute), 1, 1));
                continue;
            }
            ConfigurationSection values = section.getConfigurationSection(attribute);
            if (values == null || !isNumber(values, "from") || !isNumber(values, "to")) {
                problems.add(path + " needs the numbers from and to.");
                continue;
            }
            double bend = values.getDouble("bend", 1);
            int every = values.getInt("every", 1);
            if (!(bend > 0) || !Double.isFinite(bend)) problems.add(path + ".bend must be more than 0.");
            else if (every < 1 || every > LevelUtil.MAX_CHARACTER_LEVEL) problems.add(path + ".every must be from 1 to " + LevelUtil.MAX_CHARACTER_LEVEL + ".");
            else bonuses.put(attribute, new LevelBonus(values.getDouble("from"), values.getDouble("to"), bend, every));
        }
        return bonuses;
    }

    public static List<String> validate(ConfigurationSection discipline) {
        List<String> problems = new ArrayList<>();
        read(discipline, problems);
        ConfigurationSection messages = discipline.getConfigurationSection("levelMessages");
        if (messages != null) {
            for (String level : messages.getKeys(false)) {
                if (!level.matches("\\d{1,3}") || Integer.parseInt(level) < 1 || Integer.parseInt(level) > LevelUtil.MAX_CHARACTER_LEVEL) {
                    problems.add("levelMessages." + level + " is not a level from 1 to " + LevelUtil.MAX_CHARACTER_LEVEL + ".");
                }
            }
        }
        return problems;
    }

    private static boolean isNumber(ConfigurationSection section, String key) {
        return (section.isDouble(key) || section.isInt(key)) && Double.isFinite(section.getDouble(key));
    }
}
