package de.erethon.hecate.progression;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Locale;

/** What the equipment of a player is made for, on servers where nobody earns it. Hephaestus knows what is in it. */
public enum GearSet {
    /** Open for everyone from the start. */
    BALANCED,
    TANK,
    DAMAGE,
    /** Only for disciplines that can heal others. */
    HEALER;

    public @NotNull String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static @Nullable GearSet byKey(@NotNull String key) {
        for (GearSet set : values()) if (set.key().equals(key)) return set;
        return null;
    }
}
