package de.erethon.hecate.classes;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.events.PlayerChangeDisciplineEvent;
import de.erethon.hecate.events.PlayerChangedDisciplineEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.concurrent.CompletableFuture;

/** Gives a character another discipline. */
public final class DisciplineChange {

    private DisciplineChange() {
    }

    /** @return why the player cannot change right now, or null */
    public static @Nullable Component refusal(@NotNull Player player, @NotNull HCharacter character, @NotNull Traitline discipline) {
        Hecate plugin = Hecate.getInstance();
        boolean free = plugin.getCombatAlpha().freeSwitching();
        if (free && plugin.getArenaManager() != null && plugin.getArenaManager().isInMatch(player.getUniqueId())
                || !new PlayerChangeDisciplineEvent(player, character, discipline).callEvent()) {
            return Component.translatable("hecate.discipline.not_here");
        }
        // A change also changes the equipment there, which combat mode holds on to
        if (free && character.isInCastMode()) return Component.translatable("hecate.discipline.in_combat");
        // What players already use stays theirs, for example its equipment
        boolean locked = discipline != character.getTraitline() && !plugin.getCombatProgression().of(player.getUniqueId()).owns(discipline);
        return locked ? Component.translatable("hecate.discipline.locked") : null;
    }

    /**
     * Saves the discipline first and then changes it.
     * @param traits the traits to select
     * @return whether it worked, on the main thread
     */
    public static @NotNull CompletableFuture<Boolean> apply(@NotNull HCharacter character, @NotNull HClass hClass,
                                                            @NotNull Traitline discipline, @NotNull Integer[] traits) {
        Hecate plugin = Hecate.getInstance();
        return plugin.getDatabaseManager().updateCharacterDiscipline(character.getCharacterID(), hClass.getId(), discipline.getId(), traits)
                .handleAsync((saved, error) -> {
                    if (error != null || !Boolean.TRUE.equals(saved)) return false;
                    if (plugin.getCombatAlpha().enabled() && character.getPlayer() != null && character.getTraitline() != null) {
                        plugin.getCombatProgression().rememberTraits(character.getPlayer(), character.getTraitline(), character.getSelectedTraits());
                    }
                    character.setSelectedTraits(traits);
                    character.setHClass(hClass);
                    character.setTraitline(discipline);
                    if (character.getHPlayer().getSelectedCharacter() != character) return true;
                    if (character.getCastingManager() != null) character.getCastingManager().refreshDiscipline();
                    Player player = character.getPlayer();
                    if (player != null && player.isOnline()) new PlayerChangedDisciplineEvent(player, character, discipline).callEvent();
                    return true;
                }, Bukkit.getScheduler().getMainThreadExecutor(plugin));
    }

    /** @return the class a discipline belongs to, or null */
    public static @Nullable HClass classOf(@NotNull Traitline discipline) {
        return Hecate.getInstance().getHClasses().stream()
                .filter(candidate -> candidate.getTraitlines().contains(discipline)).findFirst().orElse(null);
    }
}
