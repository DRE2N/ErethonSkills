package de.erethon.hecate.hint;

import de.erethon.hecate.Hecate;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Entry point for every plugin that wants to explain something. Safe to call often and from any thread. */
public final class Hints {

    private Hints() {
    }

    /** Explains something the player just ran into, unless their account knows it already. */
    public static void show(@Nullable Player player, @NotNull Hint hint) {
        HintManager manager = manager();
        if (player != null && manager != null) {
            manager.show(player, hint);
        }
    }

    /** Skips the explanation because the player just did it on their own. */
    public static void learned(@Nullable Player player, @NotNull Hint hint) {
        HintManager manager = manager();
        if (player != null && manager != null) {
            manager.learned(player, hint);
        }
    }

    private static HintManager manager() {
        Hecate hecate = Hecate.getInstance();
        return hecate == null ? null : hecate.getHintManager();
    }
}
