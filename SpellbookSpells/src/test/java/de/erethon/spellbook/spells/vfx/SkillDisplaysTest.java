package de.erethon.spellbook.spells.vfx;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillDisplaysTest {

    @Test
    void decorationIsRefusedBeforeTheRest() {
        DisplayBudget.Limits limits = new DisplayBudget.Limits(8, 100);
        DisplayBudget budget = new DisplayBudget();
        for (int i = 0; i < 6; i++) assertTrue(budget.admit(limits, DisplayBudget.Rank.DECORATION));
        assertFalse(budget.admit(limits, DisplayBudget.Rank.DECORATION));
        assertTrue(budget.admit(limits, DisplayBudget.Rank.IMPORTANT));
        assertTrue(budget.admit(limits, DisplayBudget.Rank.IMPORTANT));
        assertFalse(budget.admit(limits, DisplayBudget.Rank.IMPORTANT));

        budget.release();
        assertFalse(budget.admit(limits, DisplayBudget.Rank.DECORATION));
        assertTrue(budget.admit(limits, DisplayBudget.Rank.IMPORTANT));
    }

    @Test
    void alliesLeaveRoomForEnemies() {
        DisplayBudget.Limits limits = new DisplayBudget.Limits(10, 100);
        DisplayBudget budget = new DisplayBudget();
        for (int i = 0; i < 6; i++) assertTrue(budget.admit(limits, DisplayBudget.Rank.ALLIED));
        assertFalse(budget.admit(limits, DisplayBudget.Rank.ALLIED));
        assertTrue(budget.admit(limits, DisplayBudget.Rank.IMPORTANT));
    }

    @Test
    void aTickOnlyTakesSoManyNewOnes() {
        DisplayBudget.Limits limits = new DisplayBudget.Limits(100, 4);
        DisplayBudget budget = new DisplayBudget();
        for (int i = 0; i < 3; i++) assertTrue(budget.admit(limits, DisplayBudget.Rank.DECORATION));
        assertFalse(budget.admit(limits, DisplayBudget.Rank.DECORATION));
        assertTrue(budget.admit(limits, DisplayBudget.Rank.IMPORTANT));
        assertFalse(budget.admit(limits, DisplayBudget.Rank.IMPORTANT));

        budget.nextTick();
        assertTrue(budget.admit(limits, DisplayBudget.Rank.DECORATION));
    }

    @Test
    void findsWhoeverIsInRangeAcrossSquares() {
        ViewerGrid<String> grid = new ViewerGrid<>(64);
        grid.add("beside", 63, 1);
        grid.add("across the corner", -40, -40);
        grid.add("far", 300, 0);

        List<String> near = grid.near(1, 1);
        assertEquals(2, near.size());
        assertTrue(near.contains("beside") && near.contains("across the corner"));
        assertEquals(List.of("far"), grid.near(290, 10));
    }
}
