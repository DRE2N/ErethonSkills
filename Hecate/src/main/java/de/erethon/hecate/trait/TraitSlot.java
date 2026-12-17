package de.erethon.hecate.trait;

import org.jetbrains.annotations.NotNull;

import java.util.Locale;

/** The three places a discipline has for a trait. Each holds exactly one of its options. */
public enum TraitSlot {
    /** Changes a signature skill. */
    STYLE(10, "Style", "Stil"),
    /** Changes dodging, movement or defence. */
    FOOTWORK(14, "Footwork", "Bewegung"),
    /** Changes how allies benefit in a fight. */
    BOND(18, "Bond", "Bund");

    private final int defaultLevel;
    private final String english;
    private final String german;

    TraitSlot(int defaultLevel, String english, String german) {
        this.defaultLevel = defaultLevel;
        this.english = english;
        this.german = german;
    }

    public int defaultLevel() {
        return defaultLevel;
    }

    /** Name in discipline and progress files. */
    public @NotNull String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public @NotNull String label(boolean inGerman) {
        return inGerman ? german : english;
    }
}
