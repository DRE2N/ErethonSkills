package de.erethon.hecate.charselection;

import de.erethon.aergia.Aergia;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.classes.HClass;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.data.HPlayer;
import de.erethon.hecate.events.PlayerSelectedClassEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Sound;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * The classes a new character can start with. The character is only created once the player has decided, so leaving
 * the lobby before leaves nothing behind.
 */
public class ClassSelection extends BaseSelection {

    private final HPlayer hPlayer;
    private HCharacter character;

    /** For a character that has no class yet. */
    public ClassSelection(Player player, CharacterLobby lobby) {
        this(player, lobby, false);
    }

    private ClassSelection(Player player, CharacterLobby lobby, boolean createsCharacter) {
        super(player, lobby);
        this.hPlayer = databaseManager.getHPlayer(player);
        this.character = hPlayer == null || createsCharacter ? null : hPlayer.getSelectedCharacter();
        if (hPlayer == null || !createsCharacter && (character == null || character.getClassId() != null)) {
            done();
            return;
        }
        try {
            if (playableClasses().isEmpty()) throw new IllegalStateException("No class can be played");
            open(SelectionText.tr("choose_class", SelectionText.GOLD));
        } catch (RuntimeException error) {
            done();
            Hecate.log("Could not open class selection for " + player.getUniqueId() + ": " + error);
            player.kick(Component.translatable("hecate.character.selection.error_starting", "Character selection could not be opened. Please try again."));
            return;
        }
        if (hPlayer.getCharacters().isEmpty()) {
            player.showTitle(Title.title(SelectionText.tr("welcome", SelectionText.GOLD), SelectionText.tr("choose_class", SelectionText.LIGHT),
                    Title.Times.times(Duration.ofMillis(500), Duration.ofSeconds(3), Duration.ofSeconds(1))));
        }
    }

    /** Opens the selection for a player in the lobby who wants another character. */
    static void forNewCharacter(Player player, CharacterLobby lobby) {
        new ClassSelection(player, lobby, true);
    }

    private List<HClass> playableClasses() {
        return plugin.getHClasses().stream().filter(hClass -> hClass.getStarterTraitline() != null)
                .sorted(Comparator.comparing(HClass::getId)).toList();
    }

    @Override
    protected void fillSlots(List<Location> pedestals) {
        List<HClass> classes = playableClasses();
        if (pedestals.size() < classes.size()) {
            Hecate.log("The character lobby has " + pedestals.size() + " pedestals for " + classes.size() + " classes.");
        }
        int free = Math.max(0, pedestals.size() - classes.size());
        boolean leadsBack = free > 0 && !hPlayer.getCharacters().isEmpty();
        int first = leadsBack ? Math.max(1, free / 2) : free / 2;
        if (leadsBack) {
            addSlot(new SelectionSlot(pedestals.getFirst(), null,
                    focused -> SelectionText.body(player, Component.text("← ", SelectionText.GOLD)
                            .append(SelectionText.tr("your_characters", focused ? SelectionText.LIGHT : SelectionText.GOLD))),
                    () -> SelectionText.tr("control.back", SelectionText.LIGHT),
                    sneaking -> {
                        playClick();
                        done();
                        new CharacterSelection(hPlayer, player, lobby);
                    }));
        }
        for (int i = 0; i < Math.min(classes.size(), pedestals.size()); i++) {
            HClass hClass = classes.get(i);
            addSlot(new SelectionSlot(pedestals.get(first + i), new BaseDisplay(hClass.getStarterTraitline()),
                    focused -> plate(hClass, focused),
                    () -> SelectionText.tr("control.open_class", SelectionText.LIGHT),
                    sneaking -> view(hClass)));
        }
    }

    private Component plate(HClass hClass, boolean focused) {
        Component plate = SelectionText.name(player, SelectionText.translated(player, hClass.getDisplayName()), SelectionText.color(hClass))
                .append(Component.newline()).append(SelectionText.body(player, SelectionText.gear(hClass.getStarterTraitline())));
        // The window has the text for everyone else
        return focused && !seesWindows() ? plate.append(Component.newline())
                .append(SelectionText.body(player, hClass.getDescription().colorIfAbsent(SelectionText.MUTED))) : plate;
    }

    private void view(HClass hClass) {
        playClick();
        if (seesWindows() && plugin.getClassDialog().hasPictures(hClass)) {
            plugin.getClassDialog().open(player, hClass, () -> choose(hClass));
        } else {
            confirmByClick(hClass, SelectionText.tr("control.confirm_class", SelectionText.GOLD, hClass.getDisplayName()), () -> choose(hClass));
        }
    }

    private void choose(HClass hClass) {
        if (playerIsDone || !player.isOnline()) return;
        playerIsDone = true;
        if (character != null) {
            start(hClass);
            return;
        }
        HCharacter created = new HCharacter(UUID.randomUUID(), hPlayer, 1, null, new Timestamp(System.currentTimeMillis()), new ArrayList<>());
        Executor mainThread = Bukkit.getScheduler().getMainThreadExecutor(plugin);
        hPlayer.createCharacter(created).thenComposeAsync(ignored -> {
            if (!player.isOnline() || hPlayer.getPlayer() != player) return CompletableFuture.completedFuture(false);
            hPlayer.getCharacters().add(created);
            return hPlayer.selectCharacter(created, true, true);
        }, mainThread).whenCompleteAsync((selected, error) -> {
            if (!player.isOnline() || hPlayer.getPlayer() != player) return;
            if (error == null && Boolean.TRUE.equals(selected)) {
                character = created;
                start(hClass);
                return;
            }
            Hecate.log("Could not create a character for " + player.getUniqueId() + ": " + error);
            player.sendMessage(Component.translatable("hecate.data.error_saving", Component.text("Please try again.")));
            if (hPlayer.getCharacters().contains(created)) {
                // It exists, only without a class. The player can pick it up from there.
                done();
                new CharacterSelection(hPlayer, player, lobby);
            } else {
                playerIsDone = false;
            }
        }, mainThread);
    }

    private void start(HClass selectedClass) {
        Location destination = getStartingLocation();
        player.teleportAsync(destination, PlayerTeleportEvent.TeleportCause.PLUGIN)
                .thenComposeAsync(teleported -> {
                    if (!player.isOnline() || hPlayer.getPlayer() != player) {
                        return CompletableFuture.completedFuture(false);
                    }
                    if (!teleported) {
                        return CompletableFuture.failedFuture(new IllegalStateException("Could not teleport to the character's starting location"));
                    }
                    character.setHClass(selectedClass);
                    character.setTraitline(selectedClass.getStarterTraitline());
                    return character.saveToDatabase().thenApply(ignored -> true);
                }, Bukkit.getScheduler().getMainThreadExecutor(plugin))
                .whenCompleteAsync((saved, error) -> {
                    if (!player.isOnline() || hPlayer.getPlayer() != player) return;
                    if (error != null) {
                        if (character.getHClass() == selectedClass) {
                            character.setHClass(null);
                            character.setTraitline(null);
                            if (!player.teleport(lobby.getOrigin(), PlayerTeleportEvent.TeleportCause.PLUGIN)) {
                                player.kick(Component.translatable("hecate.character.selection.error_starting", "Character selection could not be opened. Please try again."));
                                return;
                            }
                        }
                        playerIsDone = false;
                        open(SelectionText.tr("choose_class", SelectionText.GOLD));
                        reportFailure(error.getMessage());
                        return;
                    }
                    if (Boolean.TRUE.equals(saved)) finishSelection(selectedClass);
                }, Bukkit.getScheduler().getMainThreadExecutor(plugin));
    }

    private Location getStartingLocation() {
        Aergia aergia = Bukkit.getPluginManager().isPluginEnabled("Aergia") ? Aergia.inst() : null;
        if (aergia != null) {
            Location tutorial = aergia.getWarps().getWarp("tutorial");
            if (tutorial != null && tutorial.isWorldLoaded()
                    && !plugin.getHintManager().isTutorialDone(player.getUniqueId())) return tutorial;
            Location spawn = aergia.getWarps().getSpawn();
            if (spawn != null && spawn.isWorldLoaded()) return spawn;
        }
        Hecate.log("No starting warp available. Starting character " + character.getCharacterID()
                + " at the world spawn.");
        return lobby.getOrigin().getWorld().getSpawnLocation();
    }

    private void reportFailure(String reason) {
        Hecate.log("Could not finish class selection for " + character.getCharacterID() + ": " + reason);
        player.sendMessage(Component.translatable("hecate.data.error_saving", Component.text("Please try again.")));
    }

    private void finishSelection(HClass selectedClass) {
        hPlayer.setInCharacterLobby(false);
        done();
        player.showTitle(Title.title(selectedClass.getDisplayName().color(SelectionText.color(selectedClass)),
                selectedClass.getStarterTraitline().getDisplayName().colorIfAbsent(SelectionText.LIGHT)));
        player.playSound(player, Sound.BLOCK_BEACON_ACTIVATE, 0.6f, 1.3f);
        new PlayerSelectedClassEvent(player, character, selectedClass).callEvent();
    }
}
