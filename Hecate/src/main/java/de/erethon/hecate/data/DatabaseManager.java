package de.erethon.hecate.data;

import com.destroystokyo.paper.event.player.PlayerConnectionCloseEvent;
import de.erethon.bedrock.database.BedrockDBConnection;
import de.erethon.bedrock.database.EDatabaseManager;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.arenas.ArenaLeaderboardEntry;
import de.erethon.hecate.arenas.ArenaMatch;
import de.erethon.hecate.arenas.ArenaRatingChange;
import de.erethon.hecate.arenas.ArenaTeamEntry;
import de.erethon.hecate.arenas.GlickoConstants;
import de.erethon.hecate.arenas.Rating;
import de.erethon.hecate.charselection.CharacterLobby;
import de.erethon.hecate.charselection.CharacterlessStart;
import de.erethon.hecate.data.dao.BankDao;
import de.erethon.hecate.data.dao.CharacterDao;
import de.erethon.hecate.data.dao.PlayerDao;
import de.erethon.hecate.progression.CombatProgress;
import de.erethon.hecate.progression.CombatProgression;
import de.erethon.hecate.translations.TranslationManager;
import de.erethon.papyrus.events.PlayerDataRequestEvent;
import de.erethon.papyrus.events.PlayerDataSaveEvent;
import net.kyori.adventure.text.Component;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jdbi.v3.core.Handle;
import org.jdbi.v3.core.HandleCallback;

import java.io.ByteArrayInputStream;
import java.net.SocketAddress;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;

public class DatabaseManager extends EDatabaseManager implements Listener {

    private static final int DATABASE_THREADS = 4;
    /** A database that is gone must not keep the server from stopping. */
    private static final int SHUTDOWN_SECONDS = 30;

    private final Map<UUID, HPlayer> uuidToHPlayerMap = new ConcurrentHashMap<>();

    private final Map<UUID, CompletableFuture<Void>> playerWrites = new ConcurrentHashMap<>();
    private final Map<UUID, CompletableFuture<Void>> disconnectWrites = new ConcurrentHashMap<>();
    /** Bank reads and writes in the order they were asked for. A change based on an outdated bank would undo another. */
    private final SerialWork<UUID> bankWork = new SerialWork<>();
    /** Logins and changes to stored inventories, so that nobody plays with an inventory from before the change. */
    private final SerialWork<UUID> inventoryWork = new SerialWork<>();
    /** How many windows show a player's bank or are about to. */
    private final Map<UUID, Integer> openBanks = new ConcurrentHashMap<>();
    private final PlayerDao playerDao;
    private final CharacterDao characterDao;
    private final BankDao bankDao;

    public DatabaseManager(BedrockDBConnection connection) {
        super(connection, new DatabaseWorkers(DATABASE_THREADS));

        this.playerDao = getDao(PlayerDao.class);
        this.characterDao = getDao(CharacterDao.class);
        this.bankDao = getDao(BankDao.class);

        Bukkit.getPluginManager().registerEvents(this, Hecate.getInstance());
        Bukkit.getScheduler().runTaskTimer(Hecate.getInstance(), () -> uuidToHPlayerMap.values().removeIf(HPlayer::isAbandoned), 6000, 6000);
    }

    @Override
    protected CompletableFuture<Void> initializeSchema() {
        String createCharactersTable = "CREATE TABLE IF NOT EXISTS Characters (" +
                "character_id UUID PRIMARY KEY," +
                "player_id UUID," +
                "level INT," +
                "class_id VARCHAR(255)," +
                "playerdata BYTEA," +
                "created_at TIMESTAMP," +
                "locked_by TEXT," +
                "skills TEXT," +
                "traitline VARCHAR(255)," +
                "selected_traits INTEGER[]," +
                "UNIQUE (character_id))";

        String createPlayersTable = "CREATE TABLE IF NOT EXISTS Players (" +
                "player_id UUID PRIMARY KEY," +
                "last_online TIMESTAMP," +
                "last_character UUID," +
                "last_known_name VARCHAR(16))";

        String createBanksTable = "CREATE TABLE IF NOT EXISTS Banks (" +
                "player_id UUID PRIMARY KEY," +
                "bank_contents BYTEA," +
                "unlocked_pages INT DEFAULT 1," +
                "FOREIGN KEY (player_id) REFERENCES Players(player_id) ON DELETE CASCADE)";

        String createArenaRatingsTable = "CREATE TABLE IF NOT EXISTS ArenaRatings (" +
                "player_id UUID PRIMARY KEY," +
                "rating DOUBLE PRECISION," +
                "deviation DOUBLE PRECISION," +
                "volatility DOUBLE PRECISION," +
                "updated_at TIMESTAMP)";

        String createArenaMatchesTable = "CREATE TABLE IF NOT EXISTS ArenaMatches (" +
                "match_id UUID PRIMARY KEY," +
                "arena_id TEXT," +
                "mode TEXT," +
                "ranked BOOLEAN," +
                "team_size INT," +
                "started_at TIMESTAMP," +
                "ended_at TIMESTAMP," +
                "winner_team INT," +
                "reason TEXT)";

        String createArenaMatchPlayersTable = "CREATE TABLE IF NOT EXISTS ArenaMatchPlayers (" +
                "match_id UUID," +
                "player_id UUID," +
                "character_id UUID," +
                "team INT," +
                "rating_before DOUBLE PRECISION," +
                "rating_after DOUBLE PRECISION," +
                "PRIMARY KEY (match_id, player_id))";

        // The login page of the website redeems these. It has its own rights on this table, see QuestsXL/erethon-auth.
        String createWebLoginsTable = "CREATE TABLE IF NOT EXISTS web_logins (" +
                "player_id UUID PRIMARY KEY," +
                "code_hash TEXT NOT NULL," +
                "expires_at TIMESTAMPTZ NOT NULL)";

        String addForeignKeyToPlayers = "DO $$ BEGIN " +
                "IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_last_character' AND conrelid = 'players'::regclass) THEN " +
                "ALTER TABLE Players ADD CONSTRAINT fk_last_character FOREIGN KEY (last_character) REFERENCES Characters(character_id) ON DELETE SET NULL; " +
                "END IF; " +
                "END $$;";

        String addForeignKeyToCharacters = "DO $$ BEGIN " +
                "IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_player_id' AND conrelid = 'characters'::regclass) THEN " +
                "ALTER TABLE Characters ADD CONSTRAINT fk_player_id FOREIGN KEY (player_id) REFERENCES Players(player_id) ON DELETE CASCADE; " +
                "END IF; " +
                "END $$;";

        List<String> alterTableStatements = Arrays.asList(
                "ALTER TABLE Characters ADD COLUMN IF NOT EXISTS traitline VARCHAR(255)",
                "ALTER TABLE Characters ADD COLUMN IF NOT EXISTS selected_traits INTEGER[]",
                "ALTER TABLE Characters ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMP",
                "ALTER TABLE Characters ADD COLUMN IF NOT EXISTS deleted_by VARCHAR(255)",
                "ALTER TABLE Characters ADD COLUMN IF NOT EXISTS gamemode VARCHAR(20)",
                "CREATE INDEX IF NOT EXISTS idx_characters_player_id ON Characters (player_id)",
                "ALTER TABLE Players ADD COLUMN IF NOT EXISTS hint_state JSONB",
                "ALTER TABLE Players ADD COLUMN IF NOT EXISTS skill_details BOOLEAN NOT NULL DEFAULT FALSE",
                "ALTER TABLE Players ADD COLUMN IF NOT EXISTS last_known_name VARCHAR(16)",
                "ALTER TABLE Players ADD COLUMN IF NOT EXISTS web_password_hash TEXT",
                "ALTER TABLE Players ADD COLUMN IF NOT EXISTS web_enabled_at TIMESTAMP",
                "ALTER TABLE Players ADD COLUMN IF NOT EXISTS web_last_login_at TIMESTAMP",
                "ALTER TABLE Players ADD COLUMN IF NOT EXISTS web_session_version INT DEFAULT 0",
                "ALTER TABLE Banks ADD COLUMN IF NOT EXISTS bank_contents BYTEA",
                "ALTER TABLE Banks ADD COLUMN IF NOT EXISTS unlocked_pages INT DEFAULT 1",
                "ALTER TABLE ArenaMatchPlayers ADD COLUMN IF NOT EXISTS input_device VARCHAR(20)"
        );

        return CompletableFuture.runAsync(() -> { // Use our own future here as the normal one is not ready yet
            jdbi.useHandle(handle -> {
                try {
                    handle.execute(createPlayersTable);

                    handle.execute(createCharactersTable);

                    handle.execute(createBanksTable);

                    handle.execute(createArenaRatingsTable);
                    handle.execute(createArenaMatchesTable);
                    handle.execute(createArenaMatchPlayersTable);
                    handle.execute(createWebLoginsTable);
                    if (Hecate.getInstance().getCombatAlpha().enabled()) CombatProgression.createTable(handle);

                    alterTableStatements.forEach(statement -> {
                        handle.execute(statement);
                    });

                    handle.execute(addForeignKeyToCharacters);

                    handle.execute(addForeignKeyToPlayers);
                } catch (Exception e) {
                    Hecate.log("!!! Critical error with schema setup async task !!!");
                    e.printStackTrace();
                    throw new RuntimeException("Error during async schema execution", e);
                }
            });
        }, asyncExecutor);
    }

    @Override
    protected void registerCustomMappers() {
    }


    public CompletableFuture<Boolean> createOrUpdateCharacter(HCharacter character) {
        return character.saveToDatabase().thenApply(ignored -> true).exceptionally(error -> {
            Hecate.log("Error saving character " + character.getCharacterID() + ": " + error);
            return false;
        });
    }

    /** For parts of Hecate that keep their own table. */
    public <T> CompletableFuture<T> withHandle(Function<Handle, T> work) {
        return queryAsync(work::apply);
    }

    /** Every character there is, also of players who are offline. Only the ids, the class and the discipline are filled in. */
    public CompletableFuture<List<CharacterDao.FlatData>> loadAllRoles() {
        return queryAsync(handle -> handle.attach(CharacterDao.class).findAllRoles());
    }

    private static HPlayer newPlayer(UUID playerId) {
        HPlayer hPlayer = new HPlayer(playerId);
        if (Hecate.getInstance().getCombatAlpha().enabled()) hPlayer.setCombatProgress(Hecate.getInstance().getCombatProgression().empty());
        return hPlayer;
    }

    private CompletableFuture<HPlayer> loadPlayerData(UUID playerId) {
        return queryAsync(handle -> {
            // Check if player exists first
            if (!playerDao.playerExists(playerId)) {
                return null;
            }

            HPlayer hPlayer = new HPlayer(playerId);
            handle.attach(PlayerDao.class).findHintState(playerId).ifPresent(hPlayer.getHintProfile()::read);
            hPlayer.loadSkillDetails(handle.attach(PlayerDao.class).showsSkillDetails(playerId));

            List<CharacterDao.FlatData> charDataList = characterDao.findCharactersByPlayerId(playerId);
            List<HCharacter> characters = new ArrayList<>();
            for (CharacterDao.FlatData flatData : charDataList) {
                try {
                    characters.add(mapFlatDataToHCharacter(flatData, hPlayer, handle));
                } catch (SQLException e) {
                    throw new IllegalStateException("Could not read character " + flatData.getCharacterId(), e);
                }
            }
            if (Hecate.getInstance().getCombatAlpha().enabled()) {
                hPlayer.setCombatProgress(Hecate.getInstance().getCombatProgression().load(handle, playerId));
            }
            hPlayer.setCharacters(characters);
            characters.forEach(HCharacter::loadLevel); // The character selection shows them all
            UUID lastCharacter = playerDao.findLastCharacterId(playerId).orElse(null);
            if (characters.stream().anyMatch(character -> character.getCharacterID().equals(lastCharacter))) {
                hPlayer.setLastCharacter(lastCharacter);
                byte[] data = handle.attach(CharacterDao.class).findCharacterPlayerData(lastCharacter).orElse(null);
                if (data != null) {
                    try {
                        hPlayer.setLoginData(HCharacter.decodePlayerData(data));
                    } catch (IllegalStateException e) {
                        Hecate.log("Could not decode login data for character " + lastCharacter + ": " + e);
                    }
                }
            }
            return hPlayer;
        });
    }

    private HCharacter mapFlatDataToHCharacter(CharacterDao.FlatData flatData, HPlayer hPlayer, Handle handle) throws SQLException {
        List<String> skills = new ArrayList<>();
        if (flatData.getSkills() != null && !flatData.getSkills().isEmpty()) {
            skills.addAll(Arrays.asList(flatData.getSkills().split(",")));
        }

        Integer[] selectedTraits = flatData.getSelectedTraits();

        return new HCharacter(
                flatData.getCharacterId(),
                hPlayer,
                flatData.getLevel(),
                flatData.getClassId(),
                flatData.getCreatedAt(),
                flatData.getLockedBy(),
                skills,
                flatData.getTraitline(),
                selectedTraits,
                flatData.getGamemode()
        );
    }

    public CompletableFuture<Boolean> saveCharacterPlayerData(UUID characterId, byte[] playerData) {
        return executeAsync(handle -> characterDao.updateCharacterPlayerData(characterId, playerData))
                .thenApply(v -> true)
                .exceptionally(ex -> {
                    Hecate.log("Error saving playerdata for character " + characterId + ": " + ex.getMessage());
                    ex.printStackTrace();
                    return false;
                });
    }

    public CompletableFuture<byte[]> loadCharacterPlayerData(UUID characterId) {
        return queryAsync(handle -> characterDao.findCharacterPlayerData(characterId))
                .thenApply(optionalData -> optionalData.orElse(null))
                .exceptionally(ex -> {
                    Hecate.log("Error loading playerdata for character " + characterId + ": " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
    }

    public CompoundTag getPlayerDataTag(UUID characterId) {
        byte[] data = loadCharacterPlayerData(characterId).join();
        if (data == null) {
            Hecate.log("No player data found for character " + characterId);
            return null;
        }
        CompoundTag tag = new CompoundTag();
        try {
            ByteArrayInputStream inputStream = new ByteArrayInputStream(data);
            tag = NbtIo.readCompressed(inputStream, NbtAccounter.create(20 * 1024 * 1024));
            inputStream.close();
        } catch (Exception e) {
            Hecate.log("Error converting player data to CompoundTag for character " + characterId + ": " + e.getMessage());
            e.printStackTrace();
        }
        return tag;
    }

    public HPlayer getHPlayer(Player player) {
        return uuidToHPlayerMap.get(player.getUniqueId());
    }

    public HPlayer getHPlayer(UUID uuid) {
        return uuidToHPlayerMap.get(uuid);
    }

    public HCharacter getCurrentCharacter(Player player) {
        HPlayer hPlayer = getHPlayer(player);
        return hPlayer != null && hPlayer.getPlayer() == player ? hPlayer.getSelectedCharacter() : null;
    }

    public Collection<HPlayer> getLoadedPlayers() {
        return uuidToHPlayerMap.values();
    }

    public List<HCharacter> getCachedCharactersForPlayer(UUID playerId) {
        HPlayer hPlayer = uuidToHPlayerMap.get(playerId);
        return (hPlayer != null) ? hPlayer.getCharacters() : new ArrayList<>();
    }

    public CompletableFuture<List<HCharacter>> loadCharactersForPlayer(UUID playerId) {
        HPlayer tempHPlayer = uuidToHPlayerMap.get(playerId);
        if (tempHPlayer == null) {
            tempHPlayer = new HPlayer(playerId);
            HPlayer existing = uuidToHPlayerMap.putIfAbsent(playerId, tempHPlayer);
            if (existing != null) {
                tempHPlayer = existing;
            }
        }
        HPlayer finalTempHPlayer = tempHPlayer;
        return queryAsync(handle ->
                characterDao.findCharactersByPlayerId(playerId)
                        .stream()
                        .map(flatData -> {
                            try {
                                return mapFlatDataToHCharacter(flatData, finalTempHPlayer, handle);
                            } catch (Exception e) {
                                Hecate.log("Error mapping character data for player " + playerId + ": " + e.getMessage());
                                e.printStackTrace();
                                return null;
                            }
                        })
                        .filter(java.util.Objects::nonNull)
                        .collect(Collectors.toList())
        );
    }

    public CompletableFuture<Boolean> selectAndUseCharacter(UUID characterId, String lockOwner) {
        return lockCharacter(characterId, lockOwner)
                .thenCompose(lockSuccess -> {
                    if (lockSuccess) {
                        return queryAsync(handle -> {
                            CharacterDao dao = handle.attach(CharacterDao.class);
                            return dao.findCharacterById(characterId).isPresent();
                        })
                                .thenApply(found -> {
                                    if (found) {
                                        return true;
                                    } else {
                                        Hecate.log("Character " + characterId + " was locked by " + lockOwner + " but NOT found! Releasing lock.");
                                        unlockCharacter(characterId);
                                        return false;
                                    }
                                });
                    } else {
                        return CompletableFuture.completedFuture(false);
                    }
                })
                .exceptionally(ex -> {
                    Hecate.log("Error during select/lock process for character " + characterId + ": " + ex.getMessage());
                    ex.printStackTrace();
                    checkIfLockedBy(characterId, lockOwner).thenAccept(isLockedByMe -> {
                        if(isLockedByMe) {
                            unlockCharacter(characterId);
                        }
                    });
                    return false;
                });
    }

    /** Helper to check if a character is currently locked by a specific owner */
    private CompletableFuture<Boolean> checkIfLockedBy(UUID characterId, String expectedOwner) {
        return queryAsync(handle -> handle.attach(CharacterDao.class).getLockOwner(characterId))
                .thenApply(optionalOwner -> optionalOwner.map(owner -> owner.equals(expectedOwner)).orElse(false))
                .exceptionally(ex -> {
                    Hecate.log("Failed to check lock status for " + characterId + ": " + ex.getMessage());
                    return false;
                });
    }

    public void saveSkillDetails(UUID playerId, boolean shown) {
        executeAsync(handle -> handle.attach(PlayerDao.class).updateSkillDetails(playerId, shown)).exceptionally(error -> {
            Hecate.log("Error saving the tooltip choice of " + playerId + ": " + error);
            return null;
        });
    }

    public CompletableFuture<Void> savePlayerData(HPlayer hPlayer) {
        UUID playerId = hPlayer.getPlayerId();
        UUID lastCharacter = hPlayer.getLastCharacter();
        // Offline character lookups can create partial HPlayers without loaded account data.
        String hintState = hPlayer.getPlayer() == null ? null : hPlayer.getHintProfile().write();
        Timestamp now = Timestamp.from(Instant.now());
        CompletableFuture<Void> write = playerWrites.compute(playerId, (id, previous) -> {
            CompletableFuture<Void> ready = previous == null ? CompletableFuture.completedFuture(null)
                    : previous.handle((ignored, error) -> null);
            return ready.thenCompose(ignored -> executeAsync(handle -> {
                CharacterDao characters = handle.attach(CharacterDao.class);
                UUID validCharacter = lastCharacter != null && characters.findCharacterById(lastCharacter).isPresent()
                        ? lastCharacter : null;
                handle.attach(PlayerDao.class).upsertPlayer(id, now, validCharacter, hintState);
            }));
        });
        write.whenComplete((ignored, error) -> {
            playerWrites.remove(playerId, write);
            if (error != null) Hecate.log("Error saving player " + playerId + ": " + error);
        });
        return write;
    }

    public CompletableFuture<Boolean> lockCharacter(UUID characterId, String lockOwner) {
        return queryAsync(handle -> {
            CharacterDao dao = handle.attach(CharacterDao.class);
            return dao.lockCharacter(characterId, lockOwner);
        })
                .thenApply(rowsAffected -> {
                    boolean success = rowsAffected > 0;
                    if (!success) {
                        Hecate.log("Failed to acquire lock for character " + characterId + " by " + lockOwner + " (already locked or not found).");
                    }
                    return success;
                })
                .exceptionally(ex -> {
                    Hecate.log("Error locking character " + characterId + " by " + lockOwner + ": " + ex.getMessage());
                    ex.printStackTrace();
                    return false;
                });
    }

    public CompletableFuture<Void> unlockCharacter(UUID characterId) {
        return executeAsync(handle -> {
            CharacterDao dao = handle.attach(CharacterDao.class);
            int rowsAffected = dao.unlockCharacter(characterId);
            if (rowsAffected == 0) {
                Hecate.log("Unlock command for character " + characterId + " affected 0 rows (was likely already unlocked or not found).");
            }
        })
                // No .thenApply needed here, executeAsync already returns CompletableFuture<Void>
                .exceptionally(ex -> {
                    Hecate.log("Error unlocking character " + characterId + ": " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
    }

    public CompletableFuture<HCharacter> getCharacterData(UUID characterId) {
        return queryAsync(handle -> characterDao.findCharacterById(characterId))
                .thenApply(optionalFlatData -> {
                    if (optionalFlatData.isEmpty()) {
                        Hecate.log("No character found with ID " + characterId);
                        return null;
                    }
                    CharacterDao.FlatData flatData = optionalFlatData.get();
                    HPlayer hPlayer = uuidToHPlayerMap.get(flatData.getPlayerId());
                    if (hPlayer == null) {
                        hPlayer = new HPlayer(flatData.getPlayerId());
                        HPlayer existing = uuidToHPlayerMap.putIfAbsent(flatData.getPlayerId(), hPlayer);
                        if (existing != null) {
                            hPlayer = existing;
                        }
                    }
                    try(Handle handle = jdbi.open()) { // Need a handle for array mapping
                        return mapFlatDataToHCharacter(flatData, hPlayer, handle);
                    } catch (Exception e) {
                        Hecate.log("Error mapping character data for ID " + characterId + ": " + e.getMessage());
                        e.printStackTrace();
                        return null;
                    }
                })
                .exceptionally(ex -> {
                    Hecate.log("Error retrieving character data for ID " + characterId + ": " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
    }

    // --- Character Deletion Methods ---

    public CompletableFuture<Boolean> softDeleteCharacter(UUID characterId, String deletedBy) {
        return queryAsync(handle -> characterDao.softDeleteCharacter(characterId, deletedBy))
                .thenApplyAsync(rowsAffected -> {
                    boolean success = rowsAffected > 0;
                    if (success) {
                        // If this character was someone's last selected character, clear it
                        uuidToHPlayerMap.values().forEach(hPlayer -> {
                            if (characterId.equals(hPlayer.getLastCharacter())) {
                                hPlayer.setLastCharacter(null);
                                savePlayerData(hPlayer);
                            }

                            // If this character is currently selected, deselect it
                            if (hPlayer.getSelectedCharacter() != null &&
                                characterId.equals(hPlayer.getSelectedCharacter().getCharacterID())) {
                                hPlayer.setSelectedCharacter(null, false);
                            }

                            // Remove from character list
                            hPlayer.getCharacters().removeIf(character ->
                                characterId.equals(character.getCharacterID()));
                        });
                    } else {
                        Hecate.log("Failed to soft delete character " + characterId + " (not found or already deleted)");
                    }
                    return success;
                }, Bukkit.getScheduler().getMainThreadExecutor(Hecate.getInstance()))
                .exceptionally(ex -> {
                    Hecate.log("Error soft deleting character " + characterId + ": " + ex.getMessage());
                    ex.printStackTrace();
                    return false;
                });
    }

    public CompletableFuture<Boolean> restoreCharacter(UUID characterId) {
        return queryAsync(handle -> characterDao.restoreCharacter(characterId))
                .thenApply(rowsAffected -> {
                    boolean success = rowsAffected > 0;
                    if (success) {
                        // Reload the character data and add it back to the player's character list
                        getCharacterData(characterId).thenAcceptAsync(character -> {
                            if (character != null) {
                                HPlayer hPlayer = uuidToHPlayerMap.get(character.getHPlayer().getPlayerId());
                                if (hPlayer != null) {
                                    hPlayer.getCharacters().add(character);
                                }
                            }
                        }, Bukkit.getScheduler().getMainThreadExecutor(Hecate.getInstance()));
                    } else {
                        Hecate.log("Failed to restore character " + characterId + " (not found or not deleted)");
                    }
                    return success;
                })
                .exceptionally(ex -> {
                    Hecate.log("Error restoring character " + characterId + ": " + ex.getMessage());
                    ex.printStackTrace();
                    return false;
                });
    }

    // Admin methods for viewing deleted characters
    public CompletableFuture<List<HCharacter>> getDeletedCharactersForPlayer(UUID playerId) {
        HPlayer tempHPlayer = uuidToHPlayerMap.get(playerId);
        if (tempHPlayer == null) {
            tempHPlayer = new HPlayer(playerId);
            HPlayer existing = uuidToHPlayerMap.putIfAbsent(playerId, tempHPlayer);
            if (existing != null) {
                tempHPlayer = existing;
            }
        }
        HPlayer finalTempHPlayer = tempHPlayer;
        return queryAsync(handle ->
                characterDao.findDeletedCharactersByPlayerId(playerId)
                        .stream()
                        .map(flatData -> {
                            try {
                                return mapFlatDataToHCharacter(flatData, finalTempHPlayer, handle);
                            } catch (Exception e) {
                                Hecate.log("Error mapping deleted character data for player " + playerId + ": " + e.getMessage());
                                e.printStackTrace();
                                return null;
                            }
                        })
                        .filter(java.util.Objects::nonNull)
                        .collect(Collectors.toList())
        );
    }

    public CompletableFuture<List<HCharacter>> getAllCharactersForPlayer(UUID playerId, boolean includeDeleted) {
        HPlayer tempHPlayer = uuidToHPlayerMap.get(playerId);
        if (tempHPlayer == null) {
            tempHPlayer = new HPlayer(playerId);
            HPlayer existing = uuidToHPlayerMap.putIfAbsent(playerId, tempHPlayer);
            if (existing != null) {
                tempHPlayer = existing;
            }
        }
        HPlayer finalTempHPlayer = tempHPlayer;
        return queryAsync(handle -> {
            List<CharacterDao.FlatData> flatDataList = includeDeleted
                ? characterDao.findAllCharactersByPlayerId(playerId)
                : characterDao.findCharactersByPlayerId(playerId);

            return flatDataList.stream()
                    .map(flatData -> {
                        try {
                            return mapFlatDataToHCharacter(flatData, finalTempHPlayer, handle);
                        } catch (Exception e) {
                            Hecate.log("Error mapping character data for player " + playerId + ": " + e.getMessage());
                            e.printStackTrace();
                            return null;
                        }
                    })
                    .filter(java.util.Objects::nonNull)
                    .collect(Collectors.toList());
        });
    }
    // --- Event Handlers ---

    @EventHandler(priority = EventPriority.MONITOR)
    private void onPlayerQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        UUID uuid = player.getUniqueId();
        HPlayer hPlayer = getHPlayer(player);
        if (hPlayer == null || hPlayer.getPlayer() != player) return;

        hPlayer.setLastSeen(Timestamp.from(Instant.now()));
        HCharacter character = hPlayer.getSelectedCharacter();
        CompletableFuture<Void> characterSave = CompletableFuture.completedFuture(null);
        if (character != null) {
            if (hPlayer.isInCharacterLobby()) {
                characterSave = character.getPendingSave();
            } else if (character.shouldSaveInventory()) {
                character.setGamemode(player.getGameMode().name());
                characterSave = character.saveToDatabase();
            }
            characterSave = characterSave.whenComplete((ignored, error) -> unlockCharacter(character.getCharacterID()));
        }

        CombatProgress progress = hPlayer.getCombatProgress();
        CompletableFuture<Void> saved = CompletableFuture.allOf(savePlayerData(hPlayer), characterSave, hPlayer.getPendingCreation(),
                progress == null ? CompletableFuture.completedFuture(null) : progress.saved());
        disconnectWrites.put(uuid, saved);
        uuidToHPlayerMap.remove(uuid, hPlayer);
        hPlayer.setPlayer(null);
        saved.whenComplete((ignored, error) -> {
            if (error != null) Hecate.log("Error saving disconnected player " + uuid + ": " + error);
            disconnectWrites.remove(uuid, saved);
        });
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) return;
        UUID uuid = event.getUniqueId();
        HPlayer active = getHPlayer(uuid);
        if (active != null && active.getPlayer() != null) {
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, TranslationManager.inBothLanguages("hecate.data.already_connected"));
            return;
        }

        try {
            CompletableFuture<Void> pending = disconnectWrites.get(uuid);
            if (pending != null) pending.get(10, TimeUnit.SECONDS);
            inventoryWork.run(uuid, () -> loadPlayerData(uuid).thenAccept(loaded -> uuidToHPlayerMap.compute(uuid, (id, current) -> {
                if (current != null && current.getPlayer() != null) return current;
                if (!event.getConnection().isConnected()) return current; // Left or was refused while this was loading
                HPlayer joining = loaded == null ? newPlayer(id) : loaded;
                joining.setLoginAddress(event.getConnection().getClientAddress());
                return joining;
            }))).get(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, TranslationManager.inBothLanguages("hecate.data.login_failed"));
        } catch (Exception e) {
            Hecate.log("Error loading player " + uuid + ": " + e);
            event.disallow(AsyncPlayerPreLoginEvent.Result.KICK_OTHER, TranslationManager.inBothLanguages("hecate.data.login_failed"));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    private void onLoginRefused(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED || !event.getConnection().isConnected()) {
            forgetLogin(event.getUniqueId(), event.getConnection().getClientAddress());
        }
    }

    /** Also comes for players who leave while the resource pack loads. They never join, so they don't quit either. */
    @EventHandler
    private void onConnectionClose(PlayerConnectionCloseEvent event) {
        forgetLogin(event.getPlayerUniqueId(), event.getSocketAddress());
    }

    /** The web shop takes nothing from players who are about to join, so whoever gave up must not count as one. */
    private void forgetLogin(UUID uuid, SocketAddress address) {
        uuidToHPlayerMap.computeIfPresent(uuid, (id, hPlayer) -> hPlayer.isUnfinishedLogin(address) ? null : hPlayer);
    }

    @EventHandler
    private void onLogin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        HPlayer hPlayer = getHPlayer(player);
        if (hPlayer == null || hPlayer.getPlayer() != null) {
            player.kick(TranslationManager.inBothLanguages("hecate.data.login_failed"));
            return;
        }

        hPlayer.setPlayer(player);
        updateLastKnownName(player);
        HCharacter lastCharacter = hPlayer.getCharacters().stream()
                .filter(character -> character.getCharacterID().equals(hPlayer.getLastCharacter()))
                .findFirst().orElse(null);
        CompoundTag loginData = hPlayer.getLoginData();
        hPlayer.setLoginData(null);
        if (lastCharacter == null || loginData == null) {
            Bukkit.getScheduler().runTask(Hecate.getInstance(), () -> openCharacterLobby(hPlayer, player));
            return;
        }

        hPlayer.selectCharacter(lastCharacter, true, false, loginData).thenAccept(selected -> {
            if (!selected) {
                openCharacterLobby(hPlayer, player);
                return;
            }
            player.sendMessage(Component.translatable("hecate.character.selection.switched_last"));
            hPlayer.openClassSelectionIfNeeded();
        });
    }

    private void openCharacterLobby(HPlayer hPlayer, Player player) {
        if (hPlayer.getPlayer() != player || !player.isOnline()) return;
        if (Hecate.getInstance().getCombatAlpha().enabled()) {
            CharacterlessStart.enter(hPlayer, player);
            return;
        }
        CharacterLobby lobby = Hecate.getInstance().getLobbyInUse();
        if (lobby == null || !lobby.isUsable()) {
            Hecate.log("Cannot open character selection for " + player.getUniqueId() + " - invalid lobby.");
            player.kick(Component.translatable("hecate.character.selection.no_lobby", "The character lobby is unavailable. Please try again later."));
            return;
        }

        lobby.createSelectionForPlayer(player);
    }

    // This handles the vanilla auto-save of player data.
    @EventHandler
    private void onPlayerDataSave(PlayerDataSaveEvent event) {
        HPlayer hPlayer = uuidToHPlayerMap.get(event.getPlayer().getUniqueId());
        if (hPlayer != null && hPlayer.getPlayer() == event.getPlayer() && !hPlayer.isSelectingCharacter()) {
            savePlayerData(hPlayer);
            if (!hPlayer.isInCharacterLobby() && hPlayer.getSelectedCharacter() != null) {
                HCharacter character = hPlayer.getSelectedCharacter();
                if (character.shouldSaveInventory()) {
                    String currentGamemode = event.getPlayer().getGameMode().toString();
                    character.setGamemode(currentGamemode);
                    createOrUpdateCharacter(character);
                }
            }
        }
    }

    /** Persist a discipline change without serializing the live player inventory. */
    public CompletableFuture<Boolean> updateCharacterDiscipline(UUID characterId, String classId, String disciplineId,
                                                                 Integer[] selectedTraits) {
        return queryAsync(handle -> handle.attach(CharacterDao.class)
                .updateCharacterDiscipline(characterId, classId, disciplineId, selectedTraits) > 0);
    }

    // This mostly handles plugins requesting player data via the API, for example, for lastSeen values.
    @EventHandler
    private void onPlayerDataRequest(PlayerDataRequestEvent event) {
        UUID uuid = UUID.fromString(event.getUUID());
        HPlayer hPlayer = getHPlayer(uuid);
        if (hPlayer != null && hPlayer.getPlayer() == null) {
            event.setData(Optional.ofNullable(hPlayer.getLoginData()).map(CompoundTag::copy));
            return;
        }
        UUID lastCharacterId = hPlayer != null ? hPlayer.getLastCharacter() : null;
        if (lastCharacterId != null) {
            CompoundTag playerDataTag = getPlayerDataTag(lastCharacterId);
            if (playerDataTag != null) {
                event.setData(Optional.of(playerDataTag));
            } else {
                event.setData(Optional.empty());
            }
        }
    }

    // --- Util methods ---

    /**
     * When the player was last online, or 0 if that is unknown. Asks the database about players who are not loaded,
     * so call it off the main thread.
     */
    public long getLastSeen(UUID playerId) {
        HPlayer hPlayer = getHPlayer(playerId);
        if (hPlayer != null && hPlayer.getPlayer() != null) {
            return System.currentTimeMillis();
        }
        Timestamp lastSeen = hPlayer == null ? null : hPlayer.getLastSeen();
        if (lastSeen == null) {
            lastSeen = playerDao.getLastOnline(playerId);
        }
        return lastSeen == null ? 0 : lastSeen.getTime();
    }

    /**
     * Changes the stored inventories of a player who is not on the server. Refused for everyone else, as the inventory
     * they carry would replace the change with the next save.
     *
     * @return what the change returned, or nothing if it was refused
     */
    public <T> CompletableFuture<Optional<T>> changeStoredInventory(UUID playerId, HandleCallback<Optional<T>, RuntimeException> change) {
        return inventoryWork.run(playerId, () -> {
            CompletableFuture<Void> leaving = disconnectWrites.getOrDefault(playerId, CompletableFuture.completedFuture(null));
            return leaving.handle((ignored, error) -> null).thenCompose(ignored -> usesInventory(playerId)
                    ? CompletableFuture.completedFuture(Optional.<T>empty()) : transactionAsync(change));
        });
    }

    /** Whether the player is on the server or about to join. */
    public boolean usesInventory(UUID playerId) {
        HPlayer hPlayer = uuidToHPlayerMap.get(playerId);
        return hPlayer != null && (hPlayer.getPlayer() != null || hPlayer.getLoginData() != null);
    }

    // --- Bank Methods ---

    /** Loads the bank for a window. It has to be given back with {@link #closeBank(UUID)}, unless this fails. */
    public CompletableFuture<Bank> openBank(UUID playerId) {
        openBanks.merge(playerId, 1, Integer::sum);
        return loadBankData(playerId).whenComplete((bank, error) -> {
            if (error != null) closeBank(playerId);
        });
    }

    /** Call this after the window's changes were handed to {@link #saveBankData(UUID, byte[], int)}. */
    public void closeBank(UUID playerId) {
        openBanks.computeIfPresent(playerId, (id, windows) -> windows > 1 ? windows - 1 : null);
    }

    /**
     * Takes something out of the bank and saves it, with nothing else getting in between.
     * Refused while the bank is open, as the window would write the taken items back.
     *
     * @param take changes the bank. If it returns nothing, nothing is saved.
     * @return what was taken, or nothing if it wasn't saved
     */
    public <T> CompletableFuture<Optional<T>> takeFromBank(UUID playerId, Function<Bank, Optional<T>> take) {
        return bankWork.run(playerId, () -> {
            if (openBanks.containsKey(playerId)) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
            return readBank(playerId).thenCompose(bank -> {
                Optional<T> taken = take.apply(bank);
                if (taken.isEmpty()) {
                    return CompletableFuture.completedFuture(taken);
                }
                byte[] contents;
                try {
                    contents = bank.serialize();
                } catch (IllegalStateException e) { // Not saved, so nothing was taken
                    Hecate.log("Error saving bank data for " + playerId + ": " + e);
                    return CompletableFuture.completedFuture(Optional.<T>empty());
                }
                return writeBank(playerId, contents, bank.getUnlockedPages())
                        .thenApply(saved -> saved ? taken : Optional.<T>empty());
            });
        });
    }

    public CompletableFuture<Bank> loadBankData(UUID playerId) {
        return bankWork.run(playerId, () -> readBank(playerId));
    }

    public CompletableFuture<Boolean> saveBankData(UUID playerId, byte[] contents, int unlockedPages) {
        return bankWork.run(playerId, () -> writeBank(playerId, contents, unlockedPages));
    }

    private CompletableFuture<Bank> readBank(UUID playerId) {
        HPlayer hPlayer = uuidToHPlayerMap.get(playerId);
        if (hPlayer == null) {
            hPlayer = new HPlayer(playerId);
            HPlayer existing = uuidToHPlayerMap.putIfAbsent(playerId, hPlayer);
            if (existing != null) {
                hPlayer = existing;
            }
        }
        HPlayer finalHPlayer = hPlayer;

        return queryAsync(handle -> {
            byte[] contents = bankDao.findBankContents(playerId).orElse(null);
            int unlockedPages = bankDao.findUnlockedPages(playerId).orElse(Bank.DEFAULT_PAGES);
            // Fails if this does: an empty bank would overwrite the real one when it is closed
            return new Bank(finalHPlayer, contents, unlockedPages);
        });
    }

    private CompletableFuture<Boolean> writeBank(UUID playerId, byte[] contents, int unlockedPages) {
        return queryAsync(handle -> bankDao.upsertBank(playerId, contents, unlockedPages) > 0)
                .exceptionally(ex -> {
                    Hecate.log("Error saving bank data for " + playerId + ": " + ex.getMessage());
                    ex.printStackTrace();
                    return false;
                });
    }

    // --- Arena Methods ---

    public CompletableFuture<Rating> getArenaRating(UUID playerId) {
        return queryAsync(handle -> getArenaRating(handle, playerId)).exceptionally(ex -> {
            Hecate.log("Error loading arena rating for " + playerId + ": " + ex.getMessage());
            ex.printStackTrace();
            return new Rating(playerId);
        });
    }

    private Rating getArenaRating(Handle handle, UUID playerId) {
        Map<String, Object> row = handle.createQuery("SELECT rating, deviation, volatility FROM ArenaRatings WHERE player_id = :playerId")
                .bind("playerId", playerId)
                .mapToMap()
                .findOne()
                .orElse(null);
        if (row == null) {
            return new Rating(playerId);
        }
        return new Rating(playerId,
                ((Number) row.get("rating")).doubleValue(),
                ((Number) row.get("deviation")).doubleValue(),
                ((Number) row.get("volatility")).doubleValue());
    }

    public CompletableFuture<List<ArenaLeaderboardEntry>> getTopArenaRatings(int limit) {
        int safeLimit = Math.max(1, Math.min(100, limit));
        return queryAsync(handle -> handle.createQuery("SELECT ar.player_id, p.last_known_name, ar.rating, ar.deviation " +
                        "FROM ArenaRatings ar " +
                        "LEFT JOIN Players p ON p.player_id = ar.player_id " +
                        "ORDER BY ar.rating DESC LIMIT :limit")
                .bind("limit", safeLimit)
                .map((rs, ctx) -> new ArenaLeaderboardEntry(
                        rs.getObject("player_id", UUID.class),
                        rs.getString("last_known_name"),
                        rs.getDouble("rating"),
                        rs.getDouble("deviation")))
                .list()).exceptionally(ex -> {
            Hecate.log("Error loading arena leaderboard: " + ex.getMessage());
            ex.printStackTrace();
            return List.of();
        });
    }

    public CompletableFuture<Void> recordArenaMatch(ArenaMatch match, String reason) {
        return executeAsync(handle -> {
            handle.createUpdate("INSERT INTO ArenaMatches (match_id, arena_id, mode, ranked, team_size, started_at, ended_at, winner_team, reason) " +
                            "VALUES (:matchId, :arenaId, :mode, :ranked, :teamSize, NOW(), NOW(), :winnerTeam, :reason) " +
                            "ON CONFLICT (match_id) DO NOTHING")
                    .bind("matchId", match.getId())
                    .bind("arenaId", match.getArena().getId())
                    .bind("mode", match.getArena().getMode().name())
                    .bind("ranked", match.getQueueType() == de.erethon.hecate.arenas.ArenaQueueType.RANKED)
                    .bind("teamSize", match.getArena().getTeamSize())
                    .bind("winnerTeam", match.getWinner())
                    .bind("reason", reason)
                    .execute();
            for (ArenaTeamEntry team : match.getTeams()) {
                for (UUID playerId : team.getPlayers()) {
                    HPlayer hPlayer = getHPlayer(playerId);
                    UUID characterId = hPlayer != null && hPlayer.getSelectedCharacter() != null ? hPlayer.getSelectedCharacter().getCharacterID() : null;
                    Rating rating = getArenaRating(handle, playerId);
                    handle.createUpdate("INSERT INTO ArenaMatchPlayers (match_id, player_id, character_id, team, rating_before, rating_after, input_device) " +
                                    "VALUES (:matchId, :playerId, :characterId, :team, :before, :after, :inputDevice) " +
                                    "ON CONFLICT (match_id, player_id) DO UPDATE SET rating_after = EXCLUDED.rating_after")
                            .bind("matchId", match.getId())
                            .bind("playerId", playerId)
                            .bind("characterId", characterId)
                            .bind("team", team.getId())
                            .bind("before", rating.getRating())
                            .bind("after", rating.getRating())
                            .bind("inputDevice", match.getInputDevice(playerId).name())
                            .execute();
                }
            }
        }).exceptionally(ex -> {
            Hecate.log("Error recording arena match " + match.getId() + ": " + ex.getMessage());
            ex.printStackTrace();
            return null;
        });
    }

    public CompletableFuture<Map<UUID, ArenaRatingChange>> updateArenaRatings(ArenaMatch match) {
        return queryAsync(handle -> {
            Map<UUID, Rating> ratings = new HashMap<>();
            Map<UUID, ArenaRatingChange> changes = new LinkedHashMap<>();
            for (ArenaTeamEntry team : match.getTeams()) {
                for (UUID playerId : team.getPlayers()) {
                    ratings.put(playerId, getArenaRating(handle, playerId));
                }
            }
            double[] teamAverages = new double[2];
            for (ArenaTeamEntry team : match.getTeams()) {
                double total = 0;
                for (UUID playerId : team.getPlayers()) {
                    total += ratings.get(playerId).getRating();
                }
                teamAverages[team.getId()] = total / Math.max(1, team.getPlayers().size());
            }
            for (ArenaTeamEntry team : match.getTeams()) {
                int opponentTeam = 1 - team.getId();
                double score = team.getId() == match.getWinner() ? 1.0 : 0.0;
                for (UUID playerId : team.getPlayers()) {
                    Rating rating = ratings.get(playerId);
                    double before = rating.getRating();
                    Rating opponent = new Rating(UUID.nameUUIDFromBytes(("arena-team-" + opponentTeam).getBytes()), teamAverages[opponentTeam], GlickoConstants.DEFAULT_DEVIATION, GlickoConstants.DEFAULT_VOLATILITY);
                    GlickoConstants.updateRating(rating, List.of(opponent), List.of(score));
                    handle.createUpdate("INSERT INTO ArenaRatings (player_id, rating, deviation, volatility, updated_at) " +
                                    "VALUES (:playerId, :rating, :deviation, :volatility, NOW()) " +
                                    "ON CONFLICT (player_id) DO UPDATE SET rating = EXCLUDED.rating, deviation = EXCLUDED.deviation, volatility = EXCLUDED.volatility, updated_at = NOW()")
                            .bind("playerId", playerId)
                            .bind("rating", rating.getRating())
                            .bind("deviation", rating.getDeviation())
                            .bind("volatility", rating.getVolatility())
                            .execute();
                    handle.createUpdate("UPDATE ArenaMatchPlayers SET rating_after = :rating WHERE match_id = :matchId AND player_id = :playerId")
                            .bind("rating", rating.getRating())
                            .bind("matchId", match.getId())
                            .bind("playerId", playerId)
                            .execute();
                    changes.put(playerId, new ArenaRatingChange(playerId, before, rating.getRating(), rating.getDeviation()));
                }
            }
            return changes;
        }).exceptionally(ex -> {
            Hecate.log("Error updating arena ratings for match " + match.getId() + ": " + ex.getMessage());
            ex.printStackTrace();
            return Map.of();
        });
    }

    public CompletableFuture<Void> updateLastKnownName(Player player) {
        String name = player.getName();
        if (name == null || name.isBlank()) {
            return CompletableFuture.completedFuture(null);
        }
        return executeAsync(handle -> handle.attach(PlayerDao.class).updateLastKnownName(player.getUniqueId(), name))
                .exceptionally(ex -> {
                    Hecate.log("Error updating last known name for " + player.getUniqueId() + ": " + ex.getMessage());
                    ex.printStackTrace();
                    return null;
                });
    }

    // --- Shutdown handling ---

    @Override
    public void close() {
        Hecate.log("DatabaseManager is closing. Saving all player data...");
        Map<UUID, CompletableFuture<Void>> saves = new LinkedHashMap<>();
        for (HPlayer hPlayer : getLoadedPlayers()) {
            if (hPlayer.getPlayer() == null) continue;
            CompletableFuture<Void> save;
            try {
                save = saveLoadedPlayerForShutdown(hPlayer);
            } catch (Exception e) {
                save = CompletableFuture.failedFuture(e);
            }
            saves.put(hPlayer.getPlayerId(), save);
        }
        // Not only these saves: also of players who just left, of banks, arenas, settings and logins
        DatabaseWorkers workers = (DatabaseWorkers) asyncExecutor;
        try {
            int unfinished = workers.awaitIdle(SHUTDOWN_SECONDS, TimeUnit.SECONDS);
            if (unfinished > 0) Hecate.log("!!! " + unfinished + " database tasks did not finish within " + SHUTDOWN_SECONDS + " seconds and are lost !!!");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        int saved = 0;
        for (Map.Entry<UUID, CompletableFuture<Void>> save : saves.entrySet()) {
            if (save.getValue().isDone() && !save.getValue().isCompletedExceptionally()) {
                saved++;
                continue;
            }
            Hecate.log("Player " + save.getKey() + " was not saved during shutdown: "
                    + (save.getValue().isDone() ? save.getValue().exceptionNow() : "timed out"));
        }
        Hecate.log("Saved " + saved + "/" + saves.size() + " players before shutdown.");
        workers.shutdown();
        // The inherited method logs through the plugin instance that all plugins share. It is gone once one of them is disabled.
        if (dataSource instanceof com.zaxxer.hikari.HikariDataSource pool) pool.close();
    }

    private CompletableFuture<Void> saveLoadedPlayerForShutdown(HPlayer hPlayer) {
        hPlayer.setLastSeen(Timestamp.from(Instant.now()));
        HCharacter character = hPlayer.getSelectedCharacter();
        CompletableFuture<Void> saveFuture = savePlayerData(hPlayer);

        if (character == null) {
            return CompletableFuture.allOf(saveFuture, hPlayer.getPendingCreation());
        }
        if (hPlayer.isInCharacterLobby()) {
            return CompletableFuture.allOf(saveFuture, hPlayer.getPendingCreation(), character.getPendingSave());
        }

        Player player = hPlayer.getPlayer();
        if (player != null && character.shouldSaveInventory()) {
            String currentGamemode = player.getGameMode().toString();
            character.setGamemode(currentGamemode);
        } else if (!character.shouldSaveInventory()) {
            // Arena characters skip playerdata/gamemode persistence but still need unlocking.
        } else {
            Hecate.log("Skipping character playerdata save for " + character.getCharacterID() + " during shutdown because Player reference is missing.");
            return saveFuture.thenCompose(v -> unlockCharacter(character.getCharacterID()));
        }

        return CompletableFuture.allOf(saveFuture, character.saveToDatabase())
                .thenCompose(v -> unlockCharacter(character.getCharacterID()));
    }
}

