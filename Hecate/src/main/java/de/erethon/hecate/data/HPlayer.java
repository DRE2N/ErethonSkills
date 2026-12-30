package de.erethon.hecate.data;

import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.charselection.CharacterLobby;
import de.erethon.hecate.charselection.CharacterlessStart;
import de.erethon.hecate.charselection.ClassSelection;
import de.erethon.hecate.events.PlayerSelectedCharacterEvent;
import de.erethon.hecate.hint.HintProfile;
import de.erethon.hecate.progression.CombatProgress;
import de.erethon.hecate.progression.LevelUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.potion.PotionEffectType;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.net.SocketAddress;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public class HPlayer {

    /** Longer than a player can take for the resource pack before they join. */
    private static final long UNUSED_NANOS = TimeUnit.MINUTES.toNanos(10);

    private final DatabaseManager databaseManager = Hecate.getInstance().getDatabaseManager();

    private final UUID playerId;
    private final HintProfile hintProfile = new HintProfile();
    private volatile Player player;
    private Timestamp lastSeen;
    private volatile @Nullable HCharacter selectedCharacter;
    private boolean selectingCharacter;
    private boolean inCharacterLobby;
    private CompletableFuture<Void> pendingCreation = CompletableFuture.completedFuture(null);
    private final List<HCharacter> characters;
    private @Nullable UUID lastCharacter;
    private volatile @Nullable CompoundTag loginData;
    private volatile @Nullable SocketAddress loginAddress;
    private int maximumCharacters = 3;
    private volatile boolean skillDetails;
    private final long createdAt = System.nanoTime();
    private volatile @Nullable CombatProgress combatProgress;

    public HPlayer(UUID uuid) {
        this.playerId = uuid;
        this.characters = new ArrayList<>();
    }

    /** @return what the account has unlocked on a server that only has combat, null on others */
    public @Nullable CombatProgress getCombatProgress() {
        return combatProgress;
    }

    void setCombatProgress(@NotNull CombatProgress progress) {
        combatProgress = progress;
    }

    public HintProfile getHintProfile() {
        return hintProfile;
    }

    /** @return whether the tooltips of skills show how their numbers are calculated */
    public boolean showsSkillDetails() {
        return skillDetails;
    }

    public void setShowsSkillDetails(boolean shown) {
        skillDetails = shown;
        databaseManager.saveSkillDetails(playerId, shown);
    }

    void loadSkillDetails(boolean shown) {
        skillDetails = shown;
    }

    /** Whether this was only loaded for a lookup, or for someone who left before they were in the world. */
    boolean isAbandoned() {
        return player == null && System.nanoTime() - createdAt > UNUSED_NANOS;
    }

    public UUID getPlayerId() {
        return playerId;
    }

    public @Nullable Player getPlayer() {
        return player;
    }

    public void setPlayer(Player player) {
        this.player = player;
    }

    /**
     * @return the selected HCharacter of the player
     * Will return null if the player has no selected character, e.g., is in the character selection screen
     */
    public @Nullable HCharacter getSelectedCharacter() {
        return selectedCharacter;
    }

    public List<HCharacter> getCharacters() {
        return characters;
    }

    public int getMaximumCharacters() {
        return maximumCharacters;
    }

    public void setCharacters(List<HCharacter> characters) {
        this.characters.clear();
        this.characters.addAll(characters);
        if (!characters.isEmpty()) {
            this.selectedCharacter = null;
        }
    }

    public void setSelectedCharacter(@Nullable HCharacter character, boolean dontSave) {
        if (character == null) {
            selectedCharacter = null;
            return;
        }
        selectCharacter(character, dontSave, false).thenAccept(selected -> {
            if (selected) openClassSelectionIfNeeded();
        }).exceptionally(error -> {
            Hecate.log("Could not select character " + character.getCharacterID() + ": " + error);
            return null;
        });
    }

    public CompletableFuture<Boolean> selectCharacter(HCharacter character, boolean previousCharacterSaved, boolean newCharacter) {
        return selectCharacter(character, previousCharacterSaved, newCharacter, null);
    }

    CompletableFuture<Boolean> selectCharacter(HCharacter character, boolean previousCharacterSaved, boolean newCharacter,
                                               @Nullable CompoundTag preloadedData) {
        Player session = player;
        if (session == null || !session.isOnline() || selectingCharacter || !characters.contains(character)) {
            return CompletableFuture.completedFuture(false);
        }
        Hecate plugin = Hecate.getInstance();
        if (plugin.getArenaManager() != null && plugin.getArenaManager().isInMatch(playerId)) {
            session.sendMessage(Component.translatable("hecate.arena.match.no_character_switch"));
            return CompletableFuture.completedFuture(false);
        }

        if (selectedCharacter != null && selectedCharacter.isInCastMode()) {
            session.sendMessage(Component.translatable("hecate.character.selection.combat_mode_error"));
            return CompletableFuture.completedFuture(false);
        }

        selectingCharacter = true;
        session.showTitle(Title.title(Component.empty(), Component.translatable("hecate.character.lobby.loading", NamedTextColor.GRAY),
                Title.Times.times(Duration.ZERO, Duration.ofSeconds(999999), Duration.ZERO)));
        HCharacter previous = selectedCharacter;
        CompletableFuture<Void> saved = CompletableFuture.completedFuture(null);
        if (previous != null && !previousCharacterSaved && !inCharacterLobby) {
            previous.setGamemode(session.getGameMode().name());
            saved = previous.saveToDatabase();
        }
        return saved.thenCompose(ignored -> character.loadLevel())
                .thenCompose(ignored -> character.loadCharacterPlayerData(preloadedData, () -> {
                    if (previous != null && !previousCharacterSaved && !inCharacterLobby) saveBeforeSwitch(session, previous);
                }))
                .handleAsync((ignored, error) -> {
                    selectingCharacter = false;
                    if (player != session || !session.isOnline()) return false;
                    session.clearTitle();
                    if (error != null) {
                        Hecate.log("Could not load character " + character.getCharacterID() + " for " + playerId + ": " + error);
                        session.sendMessage(Component.translatable("hecate.character.selection.error_starting", "Character selection could not be opened. Please try again."));
                        return false;
                    }

                    selectedCharacter = character;
                    inCharacterLobby = character.getClassId() == null;
                    setLastCharacter(character.getCharacterID());
                    session.removePotionEffect(PotionEffectType.BLINDNESS);
                    restoreGameMode(session, character);
                    LevelUtil.displayCharLevel(session);
                    databaseManager.savePlayerData(this);
                    Bukkit.getPluginManager().callEvent(new PlayerSelectedCharacterEvent(this, character, newCharacter));
                    return true;
                }, task -> {
                    if (Bukkit.isPrimaryThread()) task.run();
                    else Bukkit.getScheduler().runTask(plugin, task);
                });
    }

    /** The first save was a few database round trips ago. Since then the player may have dropped or picked up something. */
    private static void saveBeforeSwitch(Player session, HCharacter previous) {
        if (previous.isInCastMode() || !previous.shouldSaveInventory()) {
            throw new IllegalStateException("Character " + previous.getCharacterID() + " started to fight during the switch");
        }
        previous.setGamemode(session.getGameMode().name());
        previous.saveToDatabase().exceptionally(error -> {
            Hecate.log("Could not save character " + previous.getCharacterID() + " on a switch: " + error);
            return null;
        });
    }

    public CompletableFuture<Void> createCharacter(HCharacter character) {
        if (!pendingCreation.isDone()) {
            return CompletableFuture.failedFuture(new IllegalStateException("Character creation is already in progress"));
        }
        pendingCreation = character.saveNewCharacter();
        return pendingCreation;
    }

    public CompletableFuture<Void> getPendingCreation() {
        return pendingCreation;
    }

    public boolean isInCharacterLobby() {
        return inCharacterLobby;
    }

    public void setInCharacterLobby(boolean inCharacterLobby) {
        this.inCharacterLobby = inCharacterLobby;
    }

    public void openClassSelectionIfNeeded() {
        if (selectedCharacter == null || selectedCharacter.getClassId() != null || player == null || !player.isOnline()) return;
        if (Hecate.getInstance().getCombatAlpha().enabled()) {
            CharacterlessStart.giveClassIfNeeded(this);
            return;
        }
        CharacterLobby lobby = Hecate.getInstance().getLobbyInUse();
        if (lobby == null || !lobby.isUsable() || !player.teleport(lobby.getOrigin())) {
            player.kick(Component.translatable("hecate.character.selection.no_lobby", "The character lobby is unavailable. Please try again later."));
            return;
        }
        new ClassSelection(player, lobby);
    }

    public boolean isSelectingCharacter() {
        return selectingCharacter;
    }

    private void restoreGameMode(Player session, HCharacter character) {
        GameMode gameMode = GameMode.SURVIVAL;
        String savedGameMode = character.getGamemode();
        if (savedGameMode != null && !savedGameMode.isEmpty()) {
            try {
                gameMode = GameMode.valueOf(savedGameMode);
            } catch (IllegalArgumentException e) {
                MessageUtil.log("Invalid gamemode '" + savedGameMode + "' for character " + character.getCharacterID());
            }
        }
        session.setGameMode(gameMode);
        CraftPlayer craftPlayer = (CraftPlayer) session;
        craftPlayer.getHandle().onUpdateAbilities();
        float modeId = switch (session.getGameMode()) {
            case SURVIVAL -> 0;
            case CREATIVE -> 1;
            case ADVENTURE -> 2;
            case SPECTATOR -> 3;
        };
        craftPlayer.getHandle().connection.send(new ClientboundGameEventPacket(ClientboundGameEventPacket.CHANGE_GAME_MODE, modeId));
    }

    @Nullable CompoundTag getLoginData() {
        return loginData;
    }

    void setLoginData(@Nullable CompoundTag loginData) {
        this.loginData = loginData;
    }

    void setLoginAddress(SocketAddress loginAddress) {
        this.loginAddress = loginAddress;
    }

    /** Whether this was loaded for a connection that never got into the world. Another login of the player has another port. */
    boolean isUnfinishedLogin(SocketAddress address) {
        return player == null && address.equals(loginAddress);
    }

    public void setLastCharacter(@Nullable UUID lastCharacter) {
        this.lastCharacter = lastCharacter;
    }

    public @Nullable UUID getLastCharacter() {
        return lastCharacter;
    }

    public void setLastSeen(Timestamp lastSeen) {
        this.lastSeen = lastSeen;
    }

    public Timestamp getLastSeen() {
        return lastSeen;
    }
}
