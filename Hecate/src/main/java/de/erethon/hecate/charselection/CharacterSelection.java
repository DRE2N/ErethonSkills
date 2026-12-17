package de.erethon.hecate.charselection;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.data.HPlayer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.Player;
import org.bukkit.entity.TextDisplay;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.util.Transformation;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class CharacterSelection extends BaseSelection {

    private final HPlayer hPlayer;
    private final CharacterLobby lobby;
    private final Set<TextDisplay> characterInfoDisplays = new HashSet<>(); // Separate collection for character info displays
    private final Interaction[] interactions;
    private int confirmedSlot = -1;
    private boolean ready;
    private UUID characterToDelete = null; // Track which character is pending deletion
    private long deleteRequestTime = 0; // Track when delete was requested
    private long lastSneakRightClickTime = 0; // Debounce mechanism to prevent double events

    public CharacterSelection(Player player, CharacterLobby lobby) {
        super(player);
        this.lobby = lobby;
        this.hPlayer = databaseManager.getHPlayer(player);
        this.interactions = new Interaction[lobby == null ? 0 : lobby.getPedestalLocations().size()];
        if (hPlayer == null || hPlayer.isSelectingCharacter() || hPlayer.isInCharacterLobby()
                || lobby == null || !lobby.isUsable()) {
            done();
            player.sendMessage(Component.translatable("hecate.character.selection.error_starting", "Character selection could not be opened. Please try again."));
            return;
        }
        HCharacter selected = hPlayer.getSelectedCharacter();
        if (selected != null && selected.isInCastMode()) {
            done();
            player.sendMessage(Component.translatable("hecate.character.selection.combat_mode_error"));
            return;
        }

        if (selected == null) {
            setup();
        } else {
            selected.setGamemode(player.getGameMode().name());
            selected.saveToDatabase().whenCompleteAsync((ignored, error) -> {
                if (playerIsDone || !player.isOnline()) return;
                if (error != null) {
                    failToOpen(error);
                } else {
                    setup();
                }
            }, Bukkit.getScheduler().getMainThreadExecutor(plugin));
        }
    }

    protected void setup() {
        try {
            if (!player.teleport(lobby.getOrigin(), PlayerTeleportEvent.TeleportCause.PLUGIN)) {
                throw new IllegalStateException("Could not teleport to character lobby");
            }
            hPlayer.setInCharacterLobby(true);
            for (HCharacter character : hPlayer.getCharacters()) {
                displayed.add(new CharacterDisplay(character, this));
            }
            rebuildDisplayLayout();
            ready = true;
        } catch (RuntimeException error) {
            failToOpen(error);
        }
    }

    private void failToOpen(Throwable error) {
        done();
        Hecate.log("Could not open character selection for " + player.getUniqueId() + ": " + error);
        Component message = Component.translatable("hecate.character.selection.error_starting", "Character selection could not be opened. Please try again.");
        if (hPlayer.getSelectedCharacter() == null || hPlayer.isInCharacterLobby()) {
            player.kick(message);
        } else {
            player.sendMessage(message);
        }
    }

    private void cleanupExistingEntities() {
        for (TextDisplay display : emptySlotDisplays) {
            display.remove();
        }
        emptySlotDisplays.clear();

        for (TextDisplay display : characterInfoDisplays) {
            display.remove();
        }
        characterInfoDisplays.clear();

        for (int i = 0; i < interactions.length; i++) {
            if (interactions[i] != null) {
                interactions[i].remove();
                interactions[i] = null;
            }
        }
    }

    @Override
    public void done() {
        cleanupExistingEntities();
        super.done();
    }

    public void onLeftClick(BaseDisplay display) {
        if (playerIsDone || !(display instanceof CharacterDisplay characterDisplay)) return;
        select(characterDisplay.getCharacter(), false);
    }

    private void select(HCharacter character, boolean newCharacter) {
        playerIsDone = true;
        hPlayer.selectCharacter(character, true, newCharacter).whenComplete((selected, error) -> {
            if (!player.isOnline()) return;
            if (error != null || !Boolean.TRUE.equals(selected)) {
                if (error != null) Hecate.log("Could not select " + character.getCharacterID() + ": " + error);
                playerIsDone = false;
                if (newCharacter) rebuildDisplayLayout();
                return;
            }
            done();
            hPlayer.openClassSelectionIfNeeded();
        });
    }

    public void onRightClick(BaseDisplay display) {
        // Regular right-click - could be used for character info or other features.
    }

    public void onSneakRightClick(BaseDisplay display) {
        if (playerIsDone) {
            return;
        }
        if (!(display instanceof CharacterDisplay characterDisplay)) {
            return;
        }

        HCharacter character = characterDisplay.getCharacter();
        UUID characterId = character.getCharacterID();
        long currentTime = System.currentTimeMillis();


        if (currentTime - lastSneakRightClickTime < 100) {
            return; // Fires double sometimes, just ignore
        }
        lastSneakRightClickTime = currentTime;

        if (characterToDelete != null && characterToDelete.equals(characterId) &&
            (currentTime - deleteRequestTime) < 10000) {
            performCharacterDeletion(character, characterDisplay);

        } else {
            // First click - request confirmation
            characterToDelete = characterId;
            deleteRequestTime = currentTime;

            Component className = character.getHClass() != null ?
                    character.getHClass().getDisplayName() :
                Component.translatable("hecate.misc.no_class", NamedTextColor.GRAY);

            player.sendMessage(Component.translatable("hecate.character.deletion.warning_title"));
            player.sendMessage(Component.translatable("hecate.character.deletion.warning_about_to_delete",
                className,
                Component.text(character.getLevel())));
            player.sendMessage(Component.translatable("hecate.character.deletion.warning_irreversible"));
            player.sendMessage(Component.translatable("hecate.character.deletion.warning_confirm"));
            player.sendMessage(Component.translatable("hecate.character.deletion.warning_cancel"));

            player.showTitle(Title.title(
                Component.translatable("hecate.character.deletion.title_delete"),
                Component.translatable("hecate.character.deletion.title_confirm")
            ));
        }
    }

    private void performCharacterDeletion(HCharacter character, CharacterDisplay characterDisplay) {
        Component className = character.getHClass() != null ?
                character.getHClass().getDisplayName() :
                Component.translatable("hecate.misc.no_class", NamedTextColor.GRAY);
        playerIsDone = true;
        characterToDelete = null;
        deleteRequestTime = 0;
        databaseManager.softDeleteCharacter(character.getCharacterID(), player.getName())
                .whenCompleteAsync((success, error) -> {
                    if (!player.isOnline()) return;
                    playerIsDone = false;
                    if (error != null || !Boolean.TRUE.equals(success)) {
                        player.sendMessage(Component.translatable("hecate.character.deletion.failed"));
                        return;
                    }

                    displayed.remove(characterDisplay);
                    characterDisplay.remove(player);
                    HandlerList.unregisterAll(characterDisplay);
                    player.sendMessage(Component.translatable("hecate.character.deletion.success"));
                    player.sendMessage(Component.translatable("hecate.character.deletion.success_detail",
                            className, Component.text(character.getLevel())));
                    player.sendMessage(Component.translatable("hecate.character.deletion.restore_info"));
                    player.showTitle(Title.title(
                            Component.translatable("hecate.character.deletion.title_deleted"),
                            Component.translatable("hecate.character.deletion.title_removed", className)));
                    rebuildDisplayLayout();
                }, Bukkit.getScheduler().getMainThreadExecutor(plugin));
    }

    private void rebuildDisplayLayout() {
        cleanupExistingEntities();
        for (BaseDisplay characterDisplay : displayed) {
            characterDisplay.remove(player);
        }

        // Rebuild the entire layout from scratch
        List<Location> locations = lobby.getPedestalLocations();
        for (int i = 0; i < locations.size(); i++) {
            if (i >= hPlayer.getMaximumCharacters()) {
                // Locked slot
                spawnLockedSlotDisplay(locations.get(i));
                if (interactions[i] == null) {
                    interactions[i] = spawnInteractionEntity(locations.get(i));
                }
            } else if (i < displayed.size()) {
                // Character slot - redisplay the character at the new position
                if (displayed.get(i) instanceof CharacterDisplay characterDisplay) {
                    characterDisplay.display(player, locations.get(i));
                    spawnCharacterInfoDisplay(characterDisplay.getCharacter(), locations.get(i));
                }
            } else {
                // Empty slot
                spawnEmptySlot(locations.get(i), i);
            }
        }
    }

    private void spawnEmptySlot(Location location, int index) {
        if (interactions[index] == null || !interactions[index].isValid()) {
            interactions[index] = spawnInteractionEntity(location);
        }
        try {
            spawnEmptySlotDisplay(location);
        } catch (Exception e) {
            Hecate.log("CharacterSelection: Failed to spawn empty slot text display for slot " + index + ": " + e.getMessage());
            e.printStackTrace();
        }
    }

    private void spawnCharacterInfoDisplay(HCharacter character, Location location) {
        Location locCopy = location.clone();
        locCopy.setYaw(0);
        locCopy.setPitch(0);
        locCopy.setY(locCopy.getY() + 2);
        TextDisplay display = locCopy.getWorld().spawn(locCopy, TextDisplay.class, textDisplay -> {
            textDisplay.setVisibleByDefault(false);

            Component text = character.getHClass() != null ?
                character.getHClass().getDisplayName() :
                Component.translatable("hecate.misc.no_class", NamedTextColor.GRAY);
            text = text.append(Component.newline());
            text = text.append(Component.translatable("hecate.character.info.level", Component.text(character.getLevel())));
            text = text.append(Component.newline());
            text = text.append(Component.newline());
            text = text.append(Component.translatable("hecate.character.controls.left_click_select"));
            text = text.append(Component.newline());
            text = text.append(Component.translatable("hecate.character.controls.sneak_right_click_delete"));

            String createdAt = character.getCreatedAt().toString().substring(0, 10); // Just the date
            text = text.append(Component.newline());
            text = text.append(Component.translatable("hecate.character.info.created", Component.text(createdAt)));

            if (player.hasPermission("hecate.admin")) { // Allow admins to see the character ID
                text = text.append(Component.newline());
                text = text.append(Component.text("ID: " + character.getCharacterID().toString().substring(0, 8) + "...", NamedTextColor.DARK_GRAY));
            }

            textDisplay.text(text);
            textDisplay.setBillboard(Display.Billboard.VERTICAL);
            textDisplay.setDefaultBackground(false);
            textDisplay.setBackgroundColor(org.bukkit.Color.fromARGB(0, 0, 0, 0));
            Transformation transformation = new Transformation(new Vector3f(0f), new AxisAngle4f(), new Vector3f(0.5f), new AxisAngle4f());
            textDisplay.setTransformation(transformation);
            textDisplay.setPersistent(false);
        });
        showPrivateEntity(display);
        characterInfoDisplays.add(display);
    }

    private void spawnLockedSlotDisplay(Location location) {
        Location locCopy = location.clone();
        locCopy.setYaw(0);
        locCopy.setPitch(0);
        locCopy.setY(locCopy.getY() + 1.5);

        TextDisplay display = locCopy.getWorld().spawn(locCopy, TextDisplay.class, textDisplay -> {
            textDisplay.setVisibleByDefault(false);

            Component text = Component.text("🔒", NamedTextColor.RED)
                .decoration(TextDecoration.BOLD, true)
                .append(Component.newline())
                .append(Component.translatable("hecate.character.slot.locked", NamedTextColor.GRAY));

            textDisplay.text(text);
            textDisplay.setBillboard(Display.Billboard.VERTICAL);
            textDisplay.setDefaultBackground(false);
            textDisplay.setBackgroundColor(org.bukkit.Color.fromARGB(0, 0, 0, 0));

            Transformation transformation = new Transformation(
                new Vector3f(0f),
                new AxisAngle4f(),
                new Vector3f(1.0f),
                new AxisAngle4f()
            );
            textDisplay.setTransformation(transformation);
            textDisplay.setPersistent(false);
        });

        showPrivateEntity(display);
        emptySlotDisplays.add(display);
    }

    private void spawnEmptySlotDisplay(Location location) {
        Location locCopy = location.clone();
        locCopy.setYaw(0);
        locCopy.setPitch(0);
        locCopy.setY(locCopy.getY() + 1.5);

        TextDisplay display = locCopy.getWorld().spawn(locCopy, TextDisplay.class, textDisplay -> {
            textDisplay.setVisibleByDefault(false);

            Component text = Component.text("+", NamedTextColor.GREEN)
                .decoration(TextDecoration.BOLD, true)
                .append(Component.newline())
                .append(Component.translatable("hecate.character.slot.empty", NamedTextColor.GRAY));
            textDisplay.text(text);
            textDisplay.setBillboard(Display.Billboard.VERTICAL);
            textDisplay.setDefaultBackground(false);
            textDisplay.setBackgroundColor(org.bukkit.Color.fromARGB(0, 0, 0, 0));

            Transformation transformation = new Transformation(
                new Vector3f(0f),
                new AxisAngle4f(),
                new Vector3f(1.0f),
                new AxisAngle4f()
            );
            textDisplay.setTransformation(transformation);
            textDisplay.setPersistent(false);
        });

        showPrivateEntity(display);
        emptySlotDisplays.add(display);
    }

    private Interaction spawnInteractionEntity(Location location) {
        Location locCopy = location.clone();
        locCopy.setY(locCopy.getY() + 0.5);

        Interaction interaction = locCopy.getWorld().spawn(locCopy, Interaction.class, entity -> {
            entity.setInteractionWidth(2.0f);
            entity.setInteractionHeight(3.0f);
            entity.setResponsive(true);
            entity.setVisibleByDefault(false);
            entity.setPersistent(false);
        });
        showPrivateEntity(interaction);
        return interaction;
    }

    @EventHandler
    private void onEntityInteract(PlayerInteractEntityEvent event) {
        if (!ready || playerIsDone) {
            return;
        }
        if (event.getPlayer() != player) {
            return;
        }

        // Only handle main hand interactions to prevent double triggers
        if (event.getHand() != org.bukkit.inventory.EquipmentSlot.HAND) {
            return;
        }

        if (characterToDelete != null && event.getRightClicked() instanceof Interaction) {
            characterToDelete = null;
            deleteRequestTime = 0;
            player.sendMessage(Component.translatable("hecate.character.deletion.cancelled"));
            player.showTitle(Title.title(Component.empty(), Component.empty()));
        }

        if (event.getRightClicked() instanceof Interaction interaction) {
            for (int i = 0; i < interactions.length; i++) {
                if (interactions[i] == interaction) {
                    event.setCancelled(true);
                    if (i < displayed.size()) {
                        Hecate.log("CharacterSelection: Slot " + i + " has a character, ignoring interaction");
                        return; // the interaction is in the wrong place somehow
                    }
                    if (i >= hPlayer.getMaximumCharacters()) {
                        player.sendMessage(Component.translatable("hecate.character.selection.slot_locked"));
                        player.sendMessage(Component.translatable("hecate.character.selection.slot_locked_help"));
                        player.sendMessage(Component.translatable("hecate.character.selection.slot_locked_store"));
                        return; // the slot is locked
                    }
                    // This slot is available for character creation
                    if (confirmedSlot != i) {
                        player.sendMessage(Component.translatable("hecate.character.selection.slot_empty"));
                        player.sendMessage(Component.translatable("hecate.character.selection.slot_empty_confirm"));
                        confirmedSlot = i;
                        return; // the slot is empty
                    }
                    createCharacter();
                    return;
                }
            }
        }
    }

    private void createCharacter() {
        confirmedSlot = -1;
        playerIsDone = true;
        HCharacter character = new HCharacter(UUID.randomUUID(), hPlayer, 1, null,
                new Timestamp(System.currentTimeMillis()), new ArrayList<>());
        hPlayer.createCharacter(character).whenCompleteAsync((ignored, error) -> {
            if (!player.isOnline()) return;
            if (error != null) {
                Hecate.log("Could not create character for " + player.getUniqueId() + ": " + error);
                player.sendMessage(Component.translatable("hecate.data.error_saving", Component.text(error.getMessage())));
                playerIsDone = false;
                return;
            }
            hPlayer.getCharacters().add(character);
            displayed.add(new CharacterDisplay(character, this));
            select(character, true);
        }, Bukkit.getScheduler().getMainThreadExecutor(plugin));
    }
}
