package de.erethon.hecate.arenas;

import de.erethon.hecate.Hecate;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/** For plugins that protect players from each other. An arena decides by itself who fights whom. */
public final class ArenaFights {

    private ArenaFights() {
    }

    /**
     * Whether the two are on different sides of a match that is running right now. Not during its countdown, or in the
     * break between two rounds. To be called on the main thread.
     */
    public static boolean areOpponents(@NotNull Player first, @NotNull Player second) {
        Hecate plugin = Hecate.getInstance();
        ArenaManager arenas = plugin == null ? null : plugin.getArenaManager();
        ArenaMatch match = arenas == null ? null : arenas.getMatch(first.getUniqueId());
        if (match == null || match.getState() != ArenaMatchState.LIVE || arenas.getMatch(second.getUniqueId()) != match) return false;
        ArenaTeamEntry one = match.getTeam(first.getUniqueId()), other = match.getTeam(second.getUniqueId());
        return one != null && other != null && one.getId() != other.getId();
    }
}
