package de.erethon.hecate.progression;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.data.HPlayer;
import de.erethon.tyche.events.BalanceChangeEvent;
import de.erethon.tyche.models.OwnerType;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Keeps the known level right when something else than {@link LevelUtil} changes the experience, such as a Tyche command. */
public class ExperienceListener implements Listener {

    private static final int RELOAD_DELAY = 20; // Several changes often come right after each other

    private final Hecate plugin = Hecate.getInstance();
    private final Set<UUID> waiting = ConcurrentHashMap.newKeySet();

    /** Comes from any thread. */
    @EventHandler
    public void onBalanceChange(BalanceChangeEvent event) {
        UUID characterId = event.getUUID();
        if (event.getType() != OwnerType.CHARACTER || !event.getCurrency().equals("xp_character")
                || !plugin.isEnabled() || !waiting.add(characterId)) return;
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            waiting.remove(characterId);
            for (HPlayer hPlayer : plugin.getDatabaseManager().getLoadedPlayers()) {
                HCharacter character = hPlayer.getSelectedCharacter();
                if (character != null && character.getCharacterID().equals(characterId)) character.loadLevel();
            }
        }, RELOAD_DELAY);
    }
}
