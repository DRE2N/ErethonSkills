package de.erethon.hecate.charselection;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.classes.HClass;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.data.HPlayer;
import de.erethon.rhea.RheaPrompt;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerTeleportEvent;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;

/** The characters of an account. Whoever has none goes straight to the {@link ClassSelection}. */
public class CharacterSelection extends BaseSelection {

    private final HPlayer hPlayer;

    public CharacterSelection(Player player, CharacterLobby lobby) {
        super(player, lobby);
        this.hPlayer = databaseManager.getHPlayer(player);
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
            enter();
        } else {
            selected.setGamemode(player.getGameMode().name());
            selected.saveToDatabase().whenCompleteAsync((ignored, error) -> {
                if (playerIsDone || !player.isOnline()) return;
                if (error != null) {
                    failToOpen(error);
                    return;
                }
                if (hPlayer.getSelectedCharacter() != selected || hPlayer.isSelectingCharacter() || selected.isInCastMode()
                        || !selected.shouldSaveInventory()) {
                    failToOpen(new IllegalStateException("The player went on with something else"));
                    return;
                }
                // What the player dropped or picked up in the meantime. In the lobby nothing can change anymore.
                selected.setGamemode(player.getGameMode().name());
                selected.saveToDatabase().exceptionally(failure -> {
                    Hecate.log("Could not save character " + selected.getCharacterID() + " on the way to the lobby: " + failure);
                    return null;
                });
                enter();
            }, Bukkit.getScheduler().getMainThreadExecutor(plugin));
        }
    }

    /** For players who are in the lobby already. Their last character was saved when they came here. */
    CharacterSelection(HPlayer hPlayer, Player player, CharacterLobby lobby) {
        super(player, lobby);
        this.hPlayer = hPlayer;
        try {
            show();
        } catch (RuntimeException error) {
            failToOpen(error);
        }
    }

    private void enter() {
        try {
            if (!player.teleport(lobby.getOrigin(), PlayerTeleportEvent.TeleportCause.PLUGIN)) {
                throw new IllegalStateException("Could not teleport to character lobby");
            }
            hPlayer.setInCharacterLobby(true);
            if (hPlayer.getCharacters().isEmpty()) {
                done();
                ClassSelection.forNewCharacter(player, lobby);
                return;
            }
            show();
        } catch (RuntimeException error) {
            failToOpen(error);
        }
    }

    private void show() {
        open(SelectionText.tr("your_characters", SelectionText.GOLD));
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

    @Override
    protected void fillSlots(List<Location> pedestals) {
        List<HCharacter> characters = hPlayer.getCharacters();
        for (int i = 0; i < pedestals.size(); i++) {
            Location pedestal = pedestals.get(i);
            if (i < characters.size()) {
                HCharacter character = characters.get(i);
                addSlot(new SelectionSlot(pedestal, new BaseDisplay(character.getTraitline()),
                        focused -> plate(character, focused),
                        () -> SelectionText.join(SelectionText.tr("control.play", SelectionText.LIGHT), SelectionText.tr("control.delete", SelectionText.MUTED)),
                        sneaking -> {
                            if (sneaking) askToDelete(character);
                            else select(character);
                        }));
            } else if (i < hPlayer.getMaximumCharacters()) {
                addSlot(new SelectionSlot(pedestal, null,
                        focused -> SelectionText.body(player, Component.text("+ ", SelectionText.GOLD)
                                .append(SelectionText.tr("new_character", focused ? SelectionText.LIGHT : SelectionText.GOLD))),
                        () -> SelectionText.tr("control.create", SelectionText.LIGHT),
                        sneaking -> {
                            playClick();
                            done();
                            ClassSelection.forNewCharacter(player, lobby);
                        }));
            } else {
                addSlot(new SelectionSlot(pedestal, null,
                        focused -> SelectionText.body(player, SelectionText.tr("locked", SelectionText.MUTED)),
                        () -> SelectionText.tr("locked_hint", SelectionText.MUTED),
                        sneaking -> playDenied()));
            }
        }
    }

    private Component plate(HCharacter character, boolean focused) {
        HClass hClass = character.getHClass();
        Component plate = SelectionText.name(player, SelectionText.translated(player, className(character)), SelectionText.color(hClass))
                .append(line(SelectionText.tr("level", SelectionText.LIGHT, Component.text(character.getLevel()))));
        if (character.getCharacterID().equals(hPlayer.getLastCharacter())) {
            plate = plate.append(line(SelectionText.tr("last_played", SelectionText.GOLD)));
        }
        if (!focused) return plate;
        if (character.getTraitline() != null) {
            plate = plate.append(line(character.getTraitline().getDisplayName().colorIfAbsent(SelectionText.LIGHT)));
        }
        String created = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(player.locale())
                .format(character.getCreatedAt().toInstant().atZone(ZoneId.systemDefault()));
        plate = plate.append(line(SelectionText.tr("created", SelectionText.MUTED, Component.text(created))));
        if (player.hasPermission("hecate.admin")) {
            plate = plate.append(line(Component.text("ID: " + character.getCharacterID().toString().substring(0, 8), SelectionText.MUTED)));
        }
        return plate;
    }

    private Component line(Component text) {
        return Component.newline().append(SelectionText.body(player, text));
    }

    private static Component className(HCharacter character) {
        return character.getHClass() != null ? character.getHClass().getDisplayName() : Component.translatable("hecate.misc.no_class");
    }

    private void select(HCharacter character) {
        playClick();
        playerIsDone = true;
        hPlayer.selectCharacter(character, true, false).whenComplete((selected, error) -> {
            if (!player.isOnline()) return;
            if (error != null || !Boolean.TRUE.equals(selected)) {
                if (error != null) Hecate.log("Could not select " + character.getCharacterID() + ": " + error);
                playerIsDone = false;
                return;
            }
            done();
            hPlayer.openClassSelectionIfNeeded();
        });
    }

    private void askToDelete(HCharacter character) {
        playClick();
        if (!seesWindows()) {
            confirmByClick(character, SelectionText.tr("control.confirm_delete", SelectionText.DANGER), () -> delete(character));
            return;
        }
        Component who = SelectionText.join(className(character).color(SelectionText.GOLD),
                SelectionText.tr("level", SelectionText.LIGHT, Component.text(character.getLevel())));
        prompt().confirm(player, new RheaPrompt.Labels(window("delete_title"), window("cancel"), window("cancel")),
                text("delete_title", SelectionText.GOLD),
                List.of(SelectionText.translated(player, who), Component.empty(), text("delete_info", SelectionText.LIGHT)),
                new RheaPrompt.Choice(text("delete", SelectionText.DANGER), null, clicked -> delete(character), true),
                new RheaPrompt.Choice(text("keep", SelectionText.LIGHT), null, clicked -> { }, true));
    }

    // Windows measure their text, so it has to be translated before
    private Component text(String key, TextColor color) {
        return SelectionText.translated(player, SelectionText.tr(key, color));
    }

    private Component window(String key) {
        return SelectionText.translated(player, Component.translatable("hecate.character.lobby." + key));
    }

    private void delete(HCharacter character) {
        if (playerIsDone || !hPlayer.getCharacters().contains(character)) return;
        playerIsDone = true;
        databaseManager.softDeleteCharacter(character.getCharacterID(), player.getName())
                .whenCompleteAsync((success, error) -> {
                    if (!player.isOnline()) return;
                    playerIsDone = false;
                    if (error != null || !Boolean.TRUE.equals(success)) {
                        player.sendMessage(Component.translatable("hecate.character.deletion.failed"));
                        return;
                    }
                    hPlayer.getCharacters().remove(character);
                    player.sendMessage(SelectionText.tr("deleted", SelectionText.LIGHT, className(character),
                            Component.text(character.getLevel())));
                    if (hPlayer.getCharacters().isEmpty()) {
                        done();
                        ClassSelection.forNewCharacter(player, lobby);
                    } else {
                        show();
                    }
                }, Bukkit.getScheduler().getMainThreadExecutor(plugin));
    }
}
