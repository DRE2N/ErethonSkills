package de.erethon.hecate;

import de.erethon.hecate.progression.CombatPath;
import de.erethon.hecate.progression.LevelUtil;
import org.bukkit.configuration.ConfigurationSection;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.function.Consumer;

/**
 * The rules of a server that only has combat. They come from the section "combatAlpha" of the environment.yml, so one
 * place decides for all plugins. While it is off, every rule is off too, so nobody has to ask for both.
 *
 * @param level         the level of every character, 0 if they earn it
 * @param starter       the discipline of new players, who get a character without choosing one. Null for the first one there is.
 * @param freeSwitching whether players can change to every discipline of every class
 * @param allTraits     whether every trait is open without a trial
 * @param keepItems     whether nobody loses items when they die
 * @param loot          whether dungeons give experience, items and war supplies
 * @param path          the order of the dungeons, and what they unlock
 * @param gear          the set of equipment that players get for their discipline, null for the usual starter weapon
 */
public record CombatAlpha(boolean enabled, int level, @Nullable String starter, boolean freeSwitching, boolean allTraits,
                          boolean keepItems, boolean loot, @Nullable String gear, @NotNull CombatPath path) {

    public static final CombatAlpha OFF = new CombatAlpha(false, 0, null, false, false, false, true, null, CombatPath.OPEN);

    static @NotNull CombatAlpha read(@NotNull ConfigurationSection environment, @NotNull Consumer<String> problems) {
        ConfigurationSection section = environment.getConfigurationSection("combatAlpha");
        if (section == null || !section.getBoolean("enabled")) return OFF;
        int configured = section.getInt("level", LevelUtil.MAX_CHARACTER_LEVEL);
        int level = Math.clamp(configured, 1, LevelUtil.MAX_CHARACTER_LEVEL);
        if (level != configured) problems.accept("combatAlpha.level must be from 1 to " + LevelUtil.MAX_CHARACTER_LEVEL + ", using " + level);
        String starter = section.getString("starter");
        return new CombatAlpha(true, level, starter, section.getBoolean("freeSwitching", true),
                section.getBoolean("allTraits", true), section.getBoolean("keepItems", true), section.getBoolean("loot", false),
                section.getString("gear"), CombatPath.read(section.getConfigurationSection("progression"), starter == null ? "" : starter, problems));
    }
}
