package de.erethon.hecate.charselection;

import de.erethon.aergia.Aergia;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.classes.DisciplineChange;
import de.erethon.hecate.classes.HClass;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.data.HPlayer;
import de.erethon.hecate.events.PlayerSelectedClassEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.jetbrains.annotations.NotNull;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/** Lets players in without the character lobby. Everyone has one character, and the first visit creates it. */
public final class CharacterlessStart {

    private CharacterlessStart() {
    }

    public static void enter(@NotNull HPlayer hPlayer, @NotNull Player player) {
        if (!hPlayer.getCharacters().isEmpty()) {
            hPlayer.selectCharacter(hPlayer.getCharacters().getFirst(), true, false).thenAccept(selected -> {
                if (selected) giveClassIfNeeded(hPlayer);
                else fail(hPlayer, player, "the character could not be selected");
            });
            return;
        }
        Traitline discipline = starter();
        if (discipline == null) {
            fail(hPlayer, player, "there is no discipline to start with");
            return;
        }
        HCharacter created = new HCharacter(UUID.randomUUID(), hPlayer, Hecate.getInstance().getCombatAlpha().level(),
                DisciplineChange.classOf(discipline).getId(), new Timestamp(System.currentTimeMillis()), new ArrayList<>());
        created.setTraitline(discipline);
        Executor mainThread = Bukkit.getScheduler().getMainThreadExecutor(Hecate.getInstance());
        hPlayer.createCharacter(created).thenComposeAsync(ignored -> {
            if (!player.isOnline() || hPlayer.getPlayer() != player) return CompletableFuture.completedFuture(false);
            hPlayer.getCharacters().add(created);
            return hPlayer.selectCharacter(created, true, true);
        }, mainThread).whenCompleteAsync((selected, error) -> {
            if (error != null || !Boolean.TRUE.equals(selected)) fail(hPlayer, player, String.valueOf(error));
            else arrive(player, created);
        }, mainThread);
    }

    /** For characters from before, who left the lobby without a class. */
    public static void giveClassIfNeeded(@NotNull HPlayer hPlayer) {
        HCharacter character = hPlayer.getSelectedCharacter();
        Player player = hPlayer.getPlayer();
        if (character == null || character.getClassId() != null || player == null || !player.isOnline()) return;
        Traitline discipline = starter();
        if (discipline == null) {
            fail(hPlayer, player, "there is no discipline to start with");
            return;
        }
        character.setHClass(DisciplineChange.classOf(discipline));
        character.setTraitline(discipline);
        hPlayer.setInCharacterLobby(false);
        arrive(player, character);
    }

    private static void arrive(Player player, HCharacter character) {
        player.teleport(spawn(player), PlayerTeleportEvent.TeleportCause.PLUGIN);
        character.saveToDatabase();
        new PlayerSelectedClassEvent(player, character, character.getHClass()).callEvent();
    }

    /** The configured discipline, or else the starter of the first class. */
    private static Traitline starter() {
        Hecate plugin = Hecate.getInstance();
        String id = plugin.getCombatAlpha().starter();
        Traitline configured = id == null ? null : plugin.getTraitline(id);
        if (configured != null && DisciplineChange.classOf(configured) != null) return configured;
        return plugin.getHClasses().stream().filter(hClass -> hClass.getStarterTraitline() != null)
                .min(Comparator.comparing(HClass::getId)).map(HClass::getStarterTraitline).orElse(null);
    }

    private static Location spawn(Player player) {
        Location spawn = Bukkit.getPluginManager().isPluginEnabled("Aergia") ? Aergia.inst().getWarps().getSpawn() : null;
        return spawn != null && spawn.isWorldLoaded() ? spawn : player.getWorld().getSpawnLocation();
    }

    private static void fail(HPlayer hPlayer, Player player, String reason) {
        if (!player.isOnline() || hPlayer.getPlayer() != player) return;
        Hecate.log("Could not let " + player.getUniqueId() + " in: " + reason);
        player.kick(Component.translatable("hecate.data.error_saving", Component.text("Please try again.")));
    }
}
