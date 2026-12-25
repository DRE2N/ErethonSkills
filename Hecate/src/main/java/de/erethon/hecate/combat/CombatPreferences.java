package de.erethon.hecate.combat;

import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * What a player chose for themselves in combat. How strong a dodge is stays the same for everyone.
 *
 * @param dodgeKey        null for the default of the server
 * @param dodgeBack       whether double-tapping backwards dodges too, null for the default of the server
 * @param doubleTapMillis time between the two taps, 0 for the default of the server
 * @param damageNumbers   whether numbers show the damage the player deals
 */
public record CombatPreferences(@Nullable DodgeConfig.Key dodgeKey, @Nullable Boolean dodgeBack, int doubleTapMillis, boolean damageNumbers) {

    public static final @NotNull CombatPreferences DEFAULT = new CombatPreferences(null, null, 0, true);
}
