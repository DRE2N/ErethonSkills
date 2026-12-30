package de.erethon.hecate.combat;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Leaves players with fewer dodges for a while, for example as a penalty in a boss fight. */
public final class DodgeLimits {

    private DodgeLimits() {
    }

    /**
     * Lets a player store only that many dodges. They still come back at the usual speed, and the combat HUD only shows
     * those that are left. It lasts until it is lifted, the player dies or leaves the server or the world, or until the
     * source is gone. Can be repeated at any time, for example for players who came back.
     *
     * @param source creature that is responsible for it, in the same world
     */
    public static void set(@NotNull Player player, int dodges, @NotNull Entity source) {
        DodgeState state = state(player);
        if (state != null) {
            state.limit(dodges, () -> !player.isDead() && source.isValid() && source.getWorld() == player.getWorld());
        }
    }

    public static void lift(@NotNull Player player) {
        DodgeState state = state(player);
        if (state != null) {
            state.liftLimit();
        }
    }

    private static @Nullable DodgeState state(Player player) {
        HCharacter character = Hecate.getInstance().getDatabaseManager().getCurrentCharacter(player);
        return character == null ? null : character.getEnduranceState();
    }
}
