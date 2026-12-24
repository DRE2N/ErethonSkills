package de.erethon.spellbook.spells;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.regex.Pattern;

/** Rounds calculated numbers for spell descriptions, so that players read 23 and not 23.00000033333. */
final class TooltipNumbers {

    private static final Pattern DECIMAL = Pattern.compile("-?\\d+\\.\\d+(E-?\\d+)?");

    private TooltipNumbers() {
    }

    /** Rounds all components that are nothing but a decimal number to one decimal place. */
    static void round(List<Component> components) {
        components.replaceAll(component -> component instanceof TextComponent text && DECIMAL.matcher(text.content()).matches()
                ? text.content(format(new BigDecimal(text.content()), 1)) : component);
    }

    /** @return the number with at most the given decimal places and no trailing zeros */
    static String format(double value, int places) {
        return Double.isFinite(value) ? format(BigDecimal.valueOf(value), places) : String.valueOf(value);
    }

    private static String format(BigDecimal value, int places) {
        return value.setScale(places, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }
}
