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
import org.bukkit.entity.Display;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.List;
import java.util.concurrent.CompletableFuture;

public class ClassSelection extends BaseSelection {

    private final HPlayer hPlayer;
    private final HCharacter character;
    private final CharacterLobby lobby;

    public ClassSelection(Player player, CharacterLobby lobby) {
        super(player);
        this.hPlayer = databaseManager.getHPlayer(player);
        this.lobby = lobby;
        this.character = hPlayer == null ? null : hPlayer.getSelectedCharacter();
        if (character == null || character.getClassId() != null) {
            done();
            return;
        }
        if (plugin.getHClasses().isEmpty()) {
            done();
            player.kick(Component.translatable("hecate.character.selection.error_starting", "Character selection could not be opened. Please try again."));
            return;
        }
        try {
            setup();
        } catch (RuntimeException error) {
            done();
            Hecate.log("Could not open class selection for " + player.getUniqueId() + ": " + error);
            player.kick(Component.translatable("hecate.character.selection.error_starting", "Character selection could not be opened. Please try again."));
        }
    }

    @Override
    protected void setup() {
        // Clear any existing displays from character selection
        for (TextDisplay display : emptySlotDisplays) {
            display.remove();
        }
        emptySlotDisplays.clear();

        player.sendMessage(Component.translatable("hecate.class.selection.prompt"));

        for (HClass hClass : plugin.getHClasses()) {
            if (hClass.getStarterTraitline() == null) continue; // Cannot be played yet
            ClassDisplay display = new ClassDisplay(this, hClass);
            displayed.add(display);
        }
        List<Location> locations = lobby.getPedestalLocations();
        if (locations.size() < displayed.size()) {
            player.sendMessage(Component.translatable("hecate.class.selection.not_enough_pedestals"));
        }

        for (int i = 0; i < Math.min(displayed.size(), locations.size()); i++) {
            displayed.get(i).display(player, locations.get(i));
            spawnClassInfoDisplay(((ClassDisplay) displayed.get(i)).getHClass(), locations.get(i));
        }
    }

    @Override
    public void onRightClick(BaseDisplay display) {
        if (playerIsDone) return;

        if (!(display instanceof ClassDisplay classDisplay)) {
            return;
        }
        if (classDisplay.getHClass() == null) {
            player.sendMessage(Component.translatable("hecate.class.selection.not_found"));
            return;
        }

        HClass selectedClass = classDisplay.getHClass();
        if (selectedClass.getStarterTraitline() == null) {
            reportFailure("Starter discipline is unavailable");
            return;
        }
        Location destination = getStartingLocation();

        playerIsDone = true;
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
        player.showTitle(Title.title(Component.translatable("hecate.class.selected.title"), selectedClass.getDisplayName()));
        new PlayerSelectedClassEvent(player, character, selectedClass).callEvent();
    }

    @Override
    public void onLeftClick(BaseDisplay display) {
        if (playerIsDone) return;

        if (!(display instanceof ClassDisplay classDisplay)) {
            return;
        }
        if (classDisplay.getHClass() == null) {
            player.sendMessage(Component.translatable("hecate.class.selection.not_found"));
            return;
        }

        HClass cl = classDisplay.getHClass();
        player.sendMessage(cl.getDisplayName());
        player.sendMessage(cl.getDescription());
        player.sendMessage(Component.translatable("hecate.class.selected.traitline_label",
            Component.text(cl.getStarterTraitline().getName())));
        player.sendMessage(Component.translatable("hecate.class.selection.right_click_to_select"));
    }

    private void spawnClassInfoDisplay(HClass hClass, Location location) {
        Location locCopy = location.clone();
        locCopy.setYaw(0);
        locCopy.setPitch(0);
        locCopy.setY(locCopy.getY() + 2.5);
        TextDisplay display = locCopy.getWorld().spawn(locCopy, TextDisplay.class, textDisplay -> {
            textDisplay.setVisibleByDefault(false);
            textDisplay.setPersistent(false);
            Component text = hClass.getDisplayName();
            text = text.append(Component.newline());
            text = text.append(Component.translatable("hecate.class.selection.click_learn_more"));
            textDisplay.text(text);
            textDisplay.setBillboard(Display.Billboard.VERTICAL);
            textDisplay.setDefaultBackground(false);
            textDisplay.setBackgroundColor(org.bukkit.Color.fromARGB(0, 0, 0, 0));
            Transformation transformation = new Transformation(new Vector3f(0f), new AxisAngle4f(), new Vector3f(0.7f), new AxisAngle4f());
            textDisplay.setTransformation(transformation);
        });
        showPrivateEntity(display);
        emptySlotDisplays.add(display);
    }

}
