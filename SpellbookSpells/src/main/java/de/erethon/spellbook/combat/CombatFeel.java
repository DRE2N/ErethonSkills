package de.erethon.spellbook.combat;

import org.jetbrains.annotations.NotNull;

/**
 * How hits and melee skills feel. Hecate reads it from its combat.yml.
 *
 * @param hitStop          whether strong hits hold the caster and the target for a moment
 * @param slowMotion       whether the client of the caster slows down for two ticks on the strongest hits
 * @param confirmSounds    whether the caster hears what a hit did
 * @param aimStep          how many blocks melee skills step towards an enemy that is out of reach. Half of it against players
 * @param aimTurnDegrees   how far melee skills turn a blow towards an enemy. A third of it against players
 * @param rewindMillis     how far back skills look for the place where the caster saw another player
 * @param windupDodgeCost  the share of the cooldown that a windup costs when the caster leaves it with a dodge
 * @param finisherBonus    how much more damage a finisher deals to somebody who is off balance, 0.3 = 30%
 * @param finisherBonusPlayers the same against players
 * @param airHolds         how many hits hold a creature in the air before it falls
 * @param airHoldsPlayers  the same for players
 */
public record CombatFeel(boolean hitStop, boolean slowMotion, boolean confirmSounds, double aimStep, double aimTurnDegrees,
                         int rewindMillis, double windupDodgeCost, double finisherBonus, double finisherBonusPlayers,
                         int airHolds, int airHoldsPlayers) {

    public static final CombatFeel DEFAULT = new CombatFeel(true, true, true, 1.5, 15, 150, 0.5, 0.3, 0.15, 6, 2);

    private static CombatFeel current = DEFAULT;

    public static @NotNull CombatFeel current() {
        return current;
    }

    public static void use(@NotNull CombatFeel feel) {
        current = feel;
    }
}
