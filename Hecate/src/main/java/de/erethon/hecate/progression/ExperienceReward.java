package de.erethon.hecate.progression;

import java.util.Locale;

/** Turns the size of an activity into character experience, so that authors never have to know the level curve. */
public enum ExperienceReward {

    SMALL(0.03),
    SIDE_QUEST(0.10),
    EVENT(0.10),
    STORY_QUEST(0.25),
    DUNGEON(0.40);

    /** Share for an ordinary enemy. */
    public static final double KILL = 0.003;

    /** Content further above the character than this gives no more than content at this distance. */
    private static final int LEVELS_ABOVE = 2;
    private static final double FIRST_LEVEL_HOURS = 0.25;
    private static final double LAST_LEVEL_HOURS = 2.3;
    private static final double AVERAGE_HOURS = (FIRST_LEVEL_HOURS + LAST_LEVEL_HOURS) / 2;

    private final double share;

    ExperienceReward(double share) {
        this.share = share;
    }

    /** The part of an average level that this activity fills. */
    public double share() {
        return share;
    }

    public static ExperienceReward byName(String name) {
        try {
            return name == null ? null : valueOf(name.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** @param contentLevel level of the content, or 0 for the level of the character */
    public long amount(int contentLevel, int characterLevel) {
        return amount(share, contentLevel, characterLevel);
    }

    static long amount(double share, int contentLevel, int characterLevel) {
        if (!(share > 0)) {
            return 0;
        }
        int character = Math.clamp(characterLevel, 1, LevelUtil.MAX_CHARACTER_LEVEL);
        int level = contentLevel <= 0 ? character : Math.clamp(contentLevel, 1, Math.min(LevelUtil.MAX_CHARACTER_LEVEL, character + LEVELS_ABOVE));
        double cost = LevelUtil.CHARACTER_BASE_XP * Math.pow(LevelUtil.CHARACTER_GROWTH_FACTOR, level - 1);
        return Math.max(1, Math.round(share * cost * AVERAGE_HOURS / hours(character)));
    }

    /** How long a level should take. */
    static double hours(int level) {
        double way = Math.clamp((level - 1) / (double) (LevelUtil.MAX_CHARACTER_LEVEL - 2), 0, 1);
        return FIRST_LEVEL_HOURS + (LAST_LEVEL_HOURS - FIRST_LEVEL_HOURS) * way;
    }
}
