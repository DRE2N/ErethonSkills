package de.erethon.hecate.progression;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ItemLossTest {

    @Test
    void itemsAreSafeBelowLevelTen() {
        assertTrue(ItemLossListener.keepsItems(1));
        assertTrue(ItemLossListener.keepsItems(9));
        assertFalse(ItemLossListener.keepsItems(10));
    }

    @Test
    void warnsOnceWhenItemsStopBeingSafe() {
        assertFalse(ItemLossListener.startsLosingItems(8, 9));
        assertTrue(ItemLossListener.startsLosingItems(9, 10));
        assertTrue(ItemLossListener.startsLosingItems(7, 12));
        assertFalse(ItemLossListener.startsLosingItems(10, 11));
    }
}
