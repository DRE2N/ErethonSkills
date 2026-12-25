package de.erethon.hecate.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;

public final class PrecomputedHealthDisplay {

    private static final int STEPS = 20;
    private static final Component[] BARS = buildBars("mob_health.");
    private static final Component[] BREAK = buildBars("mob_break.");
    private static final Component[] BROKEN = buildBars("mob_broken.");

    private PrecomputedHealthDisplay() { }

    public static Component getComponentAt(double healthPercentage) {
        int step = Math.clamp((int) Math.ceil(healthPercentage * STEPS), 0, STEPS);
        return BARS[step];
    }

    /**
     * The bar of a boss that control skills break.
     *
     * @param share how much is left to break, or how long it stays broken
     */
    static Component breakbar(double share, boolean broken) {
        return (broken ? BROKEN : BREAK)[Math.clamp((int) Math.ceil(share * STEPS), 0, STEPS)];
    }

    private static Component[] buildBars(String key) {
        Component[] bars = new Component[STEPS + 1];
        for (int step = 0; step <= STEPS; step++) {
            bars[step] = Component.translatable("hecate.combat." + key + step, "")
                    .shadowColor(ShadowColor.none());
        }
        return bars;
    }
}
