package de.erethon.hecate.progression;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExperienceRewardTest {

    @Test
    void takesAboutTwentyFiveHoursToTheHighestLevel() {
        double hours = 0;
        for (int level = 1; level < LevelUtil.MAX_CHARACTER_LEVEL; level++) hours += ExperienceReward.hours(level);
        assertEquals(24.2, hours, 1);
        assertEquals(0.25, ExperienceReward.hours(1), 0.001);
        assertEquals(2.3, ExperienceReward.hours(19), 0.001);
    }

    @Test
    void laterLevelsNeedMoreSideQuests() {
        assertTrue(quests(1) < 3);
        assertTrue(quests(10) > 7 && quests(10) < 13);
        assertTrue(quests(19) > 15 && quests(19) < 20);
    }

    @Test
    void contentFarAboveTheCharacterIsCapped() {
        assertEquals(ExperienceReward.SIDE_QUEST.amount(7, 5), ExperienceReward.SIDE_QUEST.amount(20, 5));
        assertTrue(ExperienceReward.SIDE_QUEST.amount(1, 15) < ExperienceReward.SIDE_QUEST.amount(0, 15));
    }

    @Test
    void rewardsGrow() {
        assertTrue(ExperienceReward.SIDE_QUEST.amount(0, 10) > ExperienceReward.SIDE_QUEST.amount(0, 1));
        assertTrue(ExperienceReward.SIDE_QUEST.amount(0, 19) > 2 * ExperienceReward.SIDE_QUEST.amount(0, 10));
    }

    @Test
    void nothingStaysNothing() {
        assertEquals(0, ExperienceReward.amount(0, 5, 5));
        assertEquals(0, ExperienceReward.amount(Double.NaN, 5, 5));
        assertTrue(ExperienceReward.amount(ExperienceReward.KILL, 1, 1) > 0);
    }

    private static double quests(int level) {
        double cost = LevelUtil.CHARACTER_BASE_XP * Math.pow(LevelUtil.CHARACTER_GROWTH_FACTOR, level - 1);
        return cost / ExperienceReward.SIDE_QUEST.amount(level, level);
    }
}
