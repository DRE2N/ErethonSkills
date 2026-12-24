package de.erethon.spellbook.spells;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TooltipNumbersTest {

    @Test
    void calculatedNumbersGetOneDecimal() {
        List<Component> values = new ArrayList<>(List.of(Component.text(23.00000033333, NamedTextColor.RED), Component.text(4.25f),
                Component.text(1.0E-5), Component.text(-0.04), Component.text(12345678.96), Component.text(8), Component.text("N/A")));
        TooltipNumbers.round(values);
        assertEquals(List.of(Component.text("23", NamedTextColor.RED), Component.text("4.3"), Component.text("0"), Component.text("0"),
                Component.text("12345679"), Component.text("8"), Component.text("N/A")), values);
    }

    @Test
    void smallSharesCanKeepMore() {
        assertEquals("0.15", TooltipNumbers.format(0.1499999, 2));
        assertEquals("100", TooltipNumbers.format(100, 1));
    }
}
