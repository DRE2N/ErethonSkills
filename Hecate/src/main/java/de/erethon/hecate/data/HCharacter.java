package de.erethon.hecate.data;

import ca.spottedleaf.dataconverter.minecraft.MCDataConverter;
import ca.spottedleaf.dataconverter.minecraft.datatypes.MCTypeRegistry;
import com.mojang.logging.LogUtils;
import de.erethon.bedrock.chat.MessageUtil;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.casting.CharacterCastingManager;
import de.erethon.hecate.classes.HClass;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.data.dao.CharacterDao;
import de.erethon.hecate.data.dao.PlayerDao;
import de.erethon.hecate.events.CombatModeReason;
import de.erethon.hecate.progression.LevelUtil;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellTrait;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueInput;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import org.bukkit.entity.Player;
import org.bukkit.event.inventory.InventoryType;
import org.bukkit.event.player.PlayerTeleportEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.InventoryView;
import org.bukkit.inventory.PlayerInventory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.sql.Timestamp;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.GZIPOutputStream;

import static net.minecraft.server.MinecraftServer.getServer;

public class HCharacter {

    private final Hecate plugin = Hecate.getInstance();
    private final DatabaseManager dbManager = plugin.getDatabaseManager();

    private final UUID characterID;
    private final HPlayer hPlayer;
    private volatile int level;
    private volatile boolean levelLoaded; // Until then the level is the one of the last save
    private final AtomicBoolean levelRefreshing = new AtomicBoolean();
    private String classId;
    private String traitlineId;
    private HClass hClass;
    private Traitline traitline;
    private Integer[] selectedTraits;
    private final Timestamp createdAt;
    private String lockedBy;
    private List<String> skills;
    private CompoundTag playerData;
    private CompletableFuture<Void> pendingSave = CompletableFuture.completedFuture(null);
    private boolean saveInventory = true;
    private boolean shouldSaveHotbarSeparately = false;
    private String gamemode;

    private CharacterCastingManager castingManager;
    private boolean ultimateLocked;
    private boolean hudHidden;
    private de.erethon.hecate.combat.DodgeState endurance;

    public de.erethon.hecate.combat.DodgeState getEnduranceState() {
        if (endurance == null) {
            endurance = new de.erethon.hecate.combat.DodgeState();
            endurance.reset(plugin.getDodgeConfig());
        }
        return endurance;
    }
    private boolean isInCastMode = false;
    private final ItemStack[] hotbar = new ItemStack[9];
    private ItemStack offhandItem;
    private ItemStack castingItem; // Store the original casting item for restoration
    private int weaponSlot; // Where the weapon of the combat mode belongs in the stored hotbar
    private boolean weaponBroken;

    public HCharacter(UUID characterID, HPlayer hPlayer, int level, String classId, Timestamp createdAt, List<String> skills) {
        this.characterID = characterID;
        this.hPlayer = hPlayer;
        this.level = level;
        this.classId = classId;
        this.createdAt = createdAt;
        this.skills = skills;
        this.selectedTraits = new Integer[]{-1, -1, -1}; // Default traits
        if (classId != null) {
            hClass = plugin.getHClass(classId);
            if (hClass != null) {
                this.traitline = hClass.getStarterTraitline(); // Default traitline
                this.traitlineId = this.traitline != null ? this.traitline.getId() : null;
            }
        }
    }

    public HCharacter(UUID characterID, HPlayer hPlayer, int level, String classId, Timestamp createdAt, String lockedBy, List<String> skills, String traitlineId, Integer[] traits, String gamemode) {
        this.characterID = characterID;
        this.hPlayer = hPlayer;
        this.level = level;
        this.classId = classId;
        this.traitlineId = traitlineId;
        this.createdAt = createdAt;
        this.lockedBy = lockedBy;
        this.skills = skills;
        this.gamemode = gamemode;
        this.selectedTraits = (traits != null) ? traits : new Integer[]{-1, -1, -1};

        refreshContentReferences();

        if (this.hClass == null) {
            Hecate.log("Class " + classId + " not found for character " + characterID);
        }
    }

    public void refreshContentReferences() {
        HClass resolvedClass = classId == null ? null : plugin.getHClass(classId);
        if (resolvedClass == null && "Assassin".equalsIgnoreCase(classId)) {
            resolvedClass = plugin.getHClass("Warlock");
        }
        hClass = resolvedClass;
        traitline = null;
        if (hClass == null) {
            return;
        }

        classId = hClass.getId();
        String disciplineId = traitlineId;
        if (disciplineId != null && classId.equalsIgnoreCase("Warlock")
                && disciplineId.regionMatches(true, 0, "Assassin", 0, "Assassin".length())) {
            disciplineId = classId + disciplineId.substring("Assassin".length());
        }
        for (Traitline candidate : hClass.getTraitlines()) {
            if (candidate.getId().equalsIgnoreCase(disciplineId)) {
                traitline = candidate;
                traitlineId = candidate.getId();
                return;
            }
        }
        ensureUnlockedTraitline(level);
    }

    /**
     * Saves the core character data (level, class, skills, traits) and the
     * current player NBT data to the database using the CharacterDao.
     * Replaces the old createOrUpdateCharacter.
     *
     * @return CompletableFuture indicating completion.
     */
    public CompletableFuture<Void> saveToDatabase() {
        if (!saveInventory) return CompletableFuture.completedFuture(null);
        return saveCharacter(capturePlayerData(false, false), false);
    }

    public CompletableFuture<Void> saveNewCharacter() {
        return saveCharacter(capturePlayerData(false, true), true);
    }

    private CompletableFuture<Void> saveCharacter(byte[] playerDataBytes, boolean newCharacter) {
        if (playerDataBytes == null) {
            Hecate.log("Failed to serialize player data for character " + characterID + ". Aborting saveToDatabase.");
            return CompletableFuture.failedFuture(new RuntimeException("Player data serialization failed"));
        }

        String skillsString = (skills != null) ? String.join(",", skills) : "";
        String currentTraitlineId = (traitline != null) ? traitline.getId() : null;
        Integer[] currentSelectedTraits = (selectedTraits != null) ? selectedTraits.clone() : new Integer[0];
        String currentGamemode = (gamemode != null) ? gamemode : "SURVIVAL";

        int savedLevel = level;
        String savedClassId = classId;
        return enqueueSave(() -> dbManager.executeAsync(handle -> handle.useTransaction(transaction -> {
            if (newCharacter) {
                transaction.attach(PlayerDao.class).updateLastOnline(hPlayer.getPlayerId());
            }
            CharacterDao dao = transaction.attach(CharacterDao.class);
            int rows = dao.upsertCharacter(
                    this.characterID,
                    this.hPlayer.getPlayerId(),
                    savedLevel,
                    savedClassId,
                    compress(playerDataBytes),
                    skillsString,
                    currentTraitlineId,
                    currentSelectedTraits,
                    currentGamemode
            );
            if (rows == 0) throw new IllegalStateException("Character upsert did not write " + characterID);
        })));
    }

    synchronized CompletableFuture<Void> getPendingSave() {
        return pendingSave;
    }

    private synchronized CompletableFuture<Void> enqueueSave(java.util.function.Supplier<CompletableFuture<Void>> write) {
        pendingSave = SerialWork.after(pendingSave, write);
        return pendingSave;
    }

    /**
     * Loads only the character's player NBT data from the database using CharacterDao.
     * Updates the internal 'playerData' field and applies it to the player.
     *
     * @return CompletableFuture indicating completion.
     */
    public CompletableFuture<Void> loadCharacterPlayerData() {
        return loadCharacterPlayerData(null, () -> { });
    }

    /** @param beforeApply runs on the main thread, right before the data replaces what the player carries */
    CompletableFuture<Void> loadCharacterPlayerData(CompoundTag preloadedData, Runnable beforeApply) {
        Player session = hPlayer.getPlayer();
        CompletableFuture<CompoundTag> data = preloadedData != null
                ? CompletableFuture.completedFuture(preloadedData)
                // Whoever comes back to a character at once must not get what it had before its last save
                : SerialWork.after(getPendingSave(), () -> dbManager.queryAsync(handle -> handle.attach(CharacterDao.class).findCharacterPlayerData(characterID)))
                        .thenApply(blob -> decodePlayerData(blob.orElseThrow(
                                () -> new IllegalStateException("Missing player data for " + characterID))));
        return data.thenAcceptAsync(tag -> {
            if (session == null || session != hPlayer.getPlayer() || !session.isOnline()) {
                throw new IllegalStateException("Player disconnected while loading " + characterID);
            }
            Location destination = getStoredLocation(tag, session.getWorld());
            beforeApply.run();
            if (!destination.equals(session.getLocation())
                    && !session.teleport(destination, PlayerTeleportEvent.TeleportCause.PLUGIN)) {
                throw new IllegalStateException("Could not restore location for " + characterID);
            }
            try {
                applyPlayerData(session, tag);
                playerData = tag;
            } catch (RuntimeException error) {
                // A partially applied inventory must never be saved to the previous character.
                hPlayer.setInCharacterLobby(true);
                session.kick(Component.translatable("hecate.character.selection.error_restoring", "Character data could not be restored. Please reconnect."));
                throw error;
            }
        }, Bukkit.getScheduler().getMainThreadExecutor(plugin));
    }

    private Location getStoredLocation(CompoundTag tag, World currentWorld) {
        World world = tag.getString("Dimension").map(NamespacedKey::fromString).map(Bukkit::getWorld)
                .orElseGet(() -> {
                    if (tag.contains("Dimension")) {
                        throw new IllegalStateException("Stored world is unavailable for " + characterID);
                    }
                    return currentWorld;
                });
        ListTag position = tag.getList("Pos").orElseThrow(
                () -> new IllegalStateException("Missing position for " + characterID));
        ListTag rotation = tag.getList("Rotation").orElseGet(ListTag::new);
        Location destination = new Location(world, position.getDoubleOr(0, Double.NaN), position.getDoubleOr(1, Double.NaN),
                position.getDoubleOr(2, Double.NaN), rotation.getFloatOr(0, 0), rotation.getFloatOr(1, 0));
        destination.checkFinite();
        return destination;
    }

    /**
     * Saves only the character's player NBT data to the database using CharacterDao.
     * Does nothing while inventory saving is off, as the player then carries things that aren't the character's.
     *
     * @param castModeSwitch Indicates if this save is happening due to a cast mode switch.
     * @return CompletableFuture indicating completion.
     */
    public CompletableFuture<Void> saveCharacterPlayerData(boolean castModeSwitch) {
        if (!saveInventory) {
            return CompletableFuture.completedFuture(null);
        }

        byte[] blobData = capturePlayerData(castModeSwitch, false);
        if (blobData == null || blobData.length == 0) {
            Hecate.log("Skipping save of null or empty player data blob for " + characterID);
            return CompletableFuture.completedFuture(null);
        }

        return enqueueSave(() -> dbManager.executeAsync(handle -> {
            CharacterDao dao = handle.attach(CharacterDao.class);
            int rows = dao.updateCharacterPlayerData(characterID, compress(blobData));
            if (rows == 0) {
                Hecate.log("Failed to update player data for character " + characterID + ": Character not found in DB (0 rows affected).");
            }
        }).exceptionally(ex -> {
            Hecate.log("Failed to save character player data for " + characterID + ": " + ex.getMessage());
            ex.printStackTrace();
            return null;
        }));
    }

    public byte[] serializePlayerDataToBlob(boolean castModeSwitch) {
        byte[] data = capturePlayerData(castModeSwitch, false);
        return data == null ? null : compress(data);
    }

    /** On any thread. The database has the data in the format of the player files, which is slow to pack. */
    static byte[] compress(byte[] data) {
        ByteArrayOutputStream packed = new ByteArrayOutputStream(data.length / 3 + 64);
        try (GZIPOutputStream gzip = new GZIPOutputStream(packed)) {
            gzip.write(data);
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return packed.toByteArray();
    }

    static byte[] toBytes(CompoundTag tag) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(16 * 1024);
        NbtIo.write(tag, new DataOutputStream(bytes));
        return bytes.toByteArray();
    }

    /**
     * What the player has at this moment, which is not packed yet. Main thread only.
     *
     * @return null when it failed, which must never be saved
     */
    private byte[] capturePlayerData(boolean castModeSwitch, boolean newCharacter) {
        Player bukkitPlayer = hPlayer.getPlayer();
        if (bukkitPlayer == null) {
            Hecate.log("Cannot serialize player data for character " + characterID + ": Player is null");
            return null;
        }
        CraftPlayer craftPlayer = (CraftPlayer) bukkitPlayer;
        net.minecraft.world.entity.player.Player nmsPlayer = craftPlayer.getHandle();

        try (ProblemReporter.ScopedCollector scopedCollector = new ProblemReporter.ScopedCollector(nmsPlayer.problemPath(), LogUtils.getLogger())) {
            TagValueOutput tag = TagValueOutput.createWithContext(scopedCollector, nmsPlayer.registryAccess());
            craftPlayer.getHandle().saveWithoutId(tag);

            tag.discard("Paper.OriginWorld");
            tag.discard("UUID");
            if (newCharacter) {
                for (String key : List.of("Inventory", "equipment", "EnderItems", "SelectedItemSlot", "XpLevel", "XpP",
                        "XpTotal", "XpSeed", "active_effects", "respawn", "RootVehicle", "ender_pearls")) {
                    tag.discard(key);
                }
            }

            String serializedHotbar = "";
            String serializedOffhand = "";
            String serializedCastingItem = "";
            if (isInCastMode || shouldSaveHotbarSeparately || castModeSwitch) {
                // Serialize hotbar
                for (int i = 0; i < 9; i++) {
                    ItemStack item = hotbar[i];
                    if (item == null || item.getType().isAir()) {
                        serializedHotbar += "empty;";
                    } else {
                        byte[] itemBytes = item.serializeAsBytes();
                        if (itemBytes != null && itemBytes.length > 0) {
                            String serialized = Base64.getEncoder().encodeToString(itemBytes);
                            serializedHotbar += serialized + ";";
                        } else {
                            serializedHotbar += "empty;";
                            Hecate.log("Failed to serialize hotbar item at index " + i + " for character " + characterID);
                        }
                    }
                }
                // Serialize offhand item
                if (offhandItem == null || offhandItem.getType().isAir()) {
                    serializedOffhand = "empty";
                } else {
                    byte[] itemBytes = offhandItem.serializeAsBytes();
                    if (itemBytes != null && itemBytes.length > 0) {
                        serializedOffhand = Base64.getEncoder().encodeToString(itemBytes);
                    } else {
                        serializedOffhand = "empty";
                        Hecate.log("Failed to serialize offhand item for character " + characterID);
                    }
                }
                // Serialize casting item
                if (castingItem != null && !castingItem.getType().isAir()) {
                    byte[] itemBytes = castingItem.serializeAsBytes();
                    if (itemBytes != null && itemBytes.length > 0) {
                        serializedCastingItem = Base64.getEncoder().encodeToString(itemBytes);
                    } else {
                        serializedCastingItem = "empty";
                        Hecate.log("Failed to serialize casting item for character " + characterID);
                    }
                } else {
                    serializedCastingItem = "empty";
                }
                shouldSaveHotbarSeparately = false;
            }

            // If we're in cast mode, we need to prevent the cast mode hotbar from being saved to the main inventory
            // and ensure the real hotbar is saved separately
            if (isInCastMode) {
                // Remove the hotbar slots (0-8) from the main inventory data to prevent cast items from being saved
                CompoundTag builtTag = tag.buildResult();
                if (builtTag.contains("Inventory")) {
                    Optional<ListTag> inventoryListOpt = builtTag.getList("Inventory");
                    if (inventoryListOpt.isEmpty()) {
                        Hecate.log("Inventory tag is not a list for character " + characterID + ", cannot filter hotbar.");
                        return null;
                    }
                    ListTag inventoryList = inventoryListOpt.get();
                    ListTag filteredInventory = new ListTag();

                    for (int i = 0; i < inventoryList.size(); i++) {
                        Optional<CompoundTag> itemTagOpt = inventoryList.getCompound(i);
                        if (itemTagOpt.isEmpty()) {
                            continue;
                        }
                        CompoundTag itemTag = itemTagOpt.get();
                        Optional<Byte> slotOpt = itemTag.getByte("Slot");
                        if (slotOpt.isEmpty()) {
                            filteredInventory.add(itemTag);
                            continue;
                        }
                        byte slot = slotOpt.get();
                        // Keep all slots except hotbar slots (0-8)
                        if (slot < 0 || slot > 8) {
                            filteredInventory.add(itemTag);
                        }
                    }
                    builtTag.put("Inventory", filteredInventory);
                }

                // Save the real hotbar separately
                if (!serializedHotbar.isEmpty()) {
                    builtTag.putString("HecateHotbar", serializedHotbar);
                }
                // Save the offhand item separately
                if (!serializedOffhand.isEmpty()) {
                    builtTag.putString("HecateOffhand", serializedOffhand);
                }
                // Save the casting item separately
                if (!serializedCastingItem.isEmpty()) {
                    builtTag.putString("HecateCastingItem", serializedCastingItem);
                }

                return toBytes(builtTag);
            } else {
                // Normal mode - save hotbar separately if needed
                if (!serializedHotbar.isEmpty()) {
                    tag.putString("HecateHotbar", serializedHotbar);
                }
                // Save the offhand item separately if needed
                if (!serializedOffhand.isEmpty()) {
                    tag.putString("HecateOffhand", serializedOffhand);
                }

                return toBytes(tag.buildResult());
            }
        } catch (Exception e) {
            Hecate.log("Failed to serialize player data for character " + characterID + " of player " + hPlayer.getPlayerId());
            e.printStackTrace();
            return null;
        }
    }

    static CompoundTag decodePlayerData(byte[] blob) {
        try (ByteArrayInputStream inputStream = new ByteArrayInputStream(blob)) {
            CompoundTag tag = NbtIo.readCompressed(inputStream, NbtAccounter.create(20 * 1024 * 1024));
            int dataVersion = NbtUtils.getDataVersion(tag, -1);
            return MCDataConverter.convertTag(MCTypeRegistry.PLAYER, tag, dataVersion, SharedConstants.getCurrentVersion().dataVersion().version());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to decode stored player data", e);
        }
    }

    private void applyPlayerData(Player bukkitPlayer, CompoundTag tag) {
        CraftPlayer craftPlayer = (CraftPlayer) bukkitPlayer;
        ServerPlayer serverPlayer = craftPlayer.getHandle();
        boolean wasInCastMode = tag.contains("HecateHotbar");

        // Remove UUID to prevent issues
        tag.remove("UUID");
        tag.remove("Motion");
        // Plugins add these for the current session. Loading would append the saved ones and run effects twice.
        tag.remove("post_effects");
        Location currentLocation = bukkitPlayer.getLocation();
        ListTag position = new ListTag();
        position.add(DoubleTag.valueOf(currentLocation.getX()));
        position.add(DoubleTag.valueOf(currentLocation.getY()));
        position.add(DoubleTag.valueOf(currentLocation.getZ()));
        tag.put("Pos", position);
        ListTag rotation = new ListTag();
        rotation.add(FloatTag.valueOf(currentLocation.getYaw()));
        rotation.add(FloatTag.valueOf(currentLocation.getPitch()));
        tag.put("Rotation", rotation);

        // Load the player data first
        try (ProblemReporter.ScopedCollector scopedCollector = new ProblemReporter.ScopedCollector(serverPlayer.problemPath(), LogUtils.getLogger())) {
            ValueInput tagInput = TagValueInput.create(scopedCollector, serverPlayer.registryAccess(), tag);
            serverPlayer.load(tagInput);
            serverPlayer.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        }

        if (wasInCastMode) {
            Optional<String> hotbarDataOpt = tag.getString("HecateHotbar");
            if (hotbarDataOpt.isPresent() && !hotbarDataOpt.get().isEmpty()) {
                String hotbarData = hotbarDataOpt.get();
                String[] hotbarItems = hotbarData.split(";");
                for (int i = 0; i < Math.min(9, hotbarItems.length); i++) {
                    String encodedItem = hotbarItems[i];
                    if (encodedItem.equals("empty")) {
                        hotbar[i] = null;
                        bukkitPlayer.getInventory().setItem(i, null);
                    } else {
                        try {
                            byte[] bytes = Base64.getDecoder().decode(encodedItem);
                            if (bytes.length > 0) {
                                hotbar[i] = ItemStack.deserializeBytes(bytes);
                                bukkitPlayer.getInventory().setItem(i, hotbar[i]);
                            } else {
                                hotbar[i] = null;
                                bukkitPlayer.getInventory().setItem(i, null);
                            }
                        } catch (IllegalArgumentException e) {
                            Hecate.log("Failed to decode Base64 hotbar item at index " + i + " for " + characterID + ": " + e.getMessage());
                            hotbar[i] = null;
                            bukkitPlayer.getInventory().setItem(i, null);
                        } catch (Exception e) { // Catch potential deserialization errors
                            Hecate.log("Failed to deserialize hotbar item at index " + i + " for " + characterID + ": " + e.getMessage());
                            hotbar[i] = null;
                            bukkitPlayer.getInventory().setItem(i, null);
                        }
                    }
                }
            } else {
                Hecate.log("No hotbar data found for cast mode character " + characterID + ", clearing hotbar");
                for (int i = 0; i < 9; i++) {
                    hotbar[i] = null;
                    bukkitPlayer.getInventory().setItem(i, null);
                }
            }

            // Restore offhand item
            Optional<String> offhandDataOpt = tag.getString("HecateOffhand");
            if (offhandDataOpt.isPresent() && !offhandDataOpt.get().isEmpty()) {
                String offhandData = offhandDataOpt.get();
                if (offhandData.equals("empty")) {
                    offhandItem = null;
                    bukkitPlayer.getInventory().setItemInOffHand(null);
                } else {
                    try {
                        byte[] bytes = Base64.getDecoder().decode(offhandData);
                        if (bytes.length > 0) {
                            offhandItem = ItemStack.deserializeBytes(bytes);
                            bukkitPlayer.getInventory().setItemInOffHand(offhandItem);
                        } else {
                            offhandItem = null;
                            bukkitPlayer.getInventory().setItemInOffHand(null);
                        }
                    } catch (IllegalArgumentException e) {
                        Hecate.log("Failed to decode Base64 offhand item for " + characterID + ": " + e.getMessage());
                        offhandItem = null;
                        bukkitPlayer.getInventory().setItemInOffHand(null);
                    } catch (Exception e) {
                        Hecate.log("Failed to deserialize offhand item for " + characterID + ": " + e.getMessage());
                        offhandItem = null;
                        bukkitPlayer.getInventory().setItemInOffHand(null);
                    }
                }
            } else {
                Hecate.log("No offhand data found for cast mode character " + characterID);
                offhandItem = null;
            }

            // Restore casting item
            Optional<String> castingItemDataOpt = tag.getString("HecateCastingItem");
            if (castingItemDataOpt.isPresent() && !castingItemDataOpt.get().isEmpty()) {
                String castingItemData = castingItemDataOpt.get();
                if (castingItemData.equals("empty")) {
                    castingItem = null;
                } else {
                    try {
                        byte[] bytes = Base64.getDecoder().decode(castingItemData);
                        if (bytes.length > 0) {
                            castingItem = ItemStack.deserializeBytes(bytes);
                        } else {
                            castingItem = null;
                        }
                    } catch (IllegalArgumentException e) {
                        Hecate.log("Failed to decode Base64 casting item for " + characterID + ": " + e.getMessage());
                        castingItem = null;
                    } catch (Exception e) {
                        Hecate.log("Failed to deserialize casting item for " + characterID + ": " + e.getMessage());
                        castingItem = null;
                    }
                }
            } else {
                Hecate.log("No casting item data found for cast mode character " + characterID);
                castingItem = null;
            }

            tag.remove("HecateHotbar");
            tag.remove("HecateOffhand");
            tag.remove("HecateCastingItem");
        }

        serverPlayer.onUpdateAbilities();
        var metadata = serverPlayer.getEntityData().getNonDefaultValues();
        if (metadata != null) {
            getServer().getPlayerList().broadcastAll(
                    new net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket(serverPlayer.getId(), metadata));
        }
        serverPlayer.containerMenu.broadcastChanges();
        serverPlayer.inventoryMenu.broadcastChanges();

        for (net.minecraft.world.effect.MobEffectInstance mobEffect : serverPlayer.getActiveEffects()) {
            serverPlayer.connection.send(new net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket(serverPlayer.getId(), mobEffect, false));
        }

        getServer().getPlayerList().sendAllPlayerInfo(serverPlayer);

        serverPlayer.connection.send(new net.minecraft.network.protocol.game.ClientboundSetHealthPacket(serverPlayer.getHealth(), serverPlayer.getFoodData().getFoodLevel(), serverPlayer.getFoodData().getSaturationLevel()));


        // Spellbook:
        craftPlayer.getUnlockedSpells().clear();
        craftPlayer.getPassiveSpells().clear(); // Not used anymore, I think
        craftPlayer.getActiveSpells().clear(); // Same
        for (String spellId : skills) {
            if (spellId != null && !spellId.isEmpty()) {
                SpellData sData = Bukkit.getServer().getSpellbookAPI().getLibrary().getSpellByID(spellId);
                if (sData != null) craftPlayer.getUnlockedSpells().add(sData);
            }
        }

    }

    public void switchCastMode(CombatModeReason reason, boolean newMode) {
        Player player = getPlayer();
        if (player == null || !player.isOnline()) return;
        if (!newMode && reason != CombatModeReason.ARENA && plugin.getArenaManager() != null && plugin.getArenaManager().isInMatch(player.getUniqueId())) {
            player.sendMessage(net.kyori.adventure.text.Component.translatable("hecate.arena.match.combat_locked"));
            return;
        }
        if (newMode == isInCastMode) return;
        if (newMode) {
            if (player.isDead() || hPlayer.isSelectingCharacter()) return; // The hotbar is about to drop or to be replaced
            refreshContentReferences();
            if (hClass == null || traitline == null) {
                Hecate.log("Cannot enter combat mode for character " + characterID + ": archetype="
                        + classId + ", discipline=" + traitlineId);
                MessageUtil.sendMessage(getPlayer(), "<red>Your archetype or discipline could not be loaded.");
                return;
            }
        }
        if (castingManager == null) {
            castingManager = new CharacterCastingManager(this);
            castingManager.setUltimateLocked(ultimateLocked);
            castingManager.setHudHidden(hudHidden);
        }

        if (newMode) {
            takeBackItems(player);
            // Everything up to the skills in the hotbar happens in one go. If the player could still move an item after
            // it was stored, leaving combat mode would bring it back a second time.
            for (int i = 0; i < 9; i++) {
                hotbar[i] = player.getInventory().getItem(i);
            }
            weaponSlot = player.getInventory().getHeldItemSlot();
            ItemStack weapon = player.getInventory().getItemInMainHand();
            offhandItem = player.getInventory().getItemInOffHand();
            castingItem = weapon != null ? weapon.clone() : null; // Store the casting item for restoration
            shouldSaveHotbarSeparately = true;

            saveCharacterPlayerData(true);
            try {
                castingManager.switchCastMode(reason, true, weapon);
                isInCastMode = true;
            } catch (Throwable e) { // Whatever it is, the player must not be left with the skills as items
                Hecate.log("Error switching to cast mode for " + characterID);
                e.printStackTrace();
                restoreStoredHands(player);
            }
        } else {
            if (player.isOnline()) {
                castingManager.switchCastMode(reason, false, null);
                isInCastMode = false;
                restoreStoredHands(player);
                saveCharacterPlayerData(false);
            }
        }
    }

    /** Items in an open window or on the cursor could return into the hotbar during combat, which is thrown away after it. */
    private static void takeBackItems(Player player) {
        InventoryView view = player.getOpenInventory();
        boolean own = view.getType() == InventoryType.CRAFTING || view.getType() == InventoryType.CREATIVE;
        if (!own || !view.getTopInventory().isEmpty() || !view.getCursor().isEmpty()) player.closeInventory();
    }

    /** Combat mode fights with a copy of the weapon, so the real one has to take the same wear. */
    public void setWeaponDamage(int damage) {
        if (!isInCastMode || weaponBroken) return;
        ItemStack weapon = hotbar[weaponSlot];
        if (weapon != null && !weapon.isEmpty()) weapon.setData(DataComponentTypes.DAMAGE, damage);
        if (castingItem != null && !castingItem.isEmpty()) castingItem.setData(DataComponentTypes.DAMAGE, damage);
        castingManager.setWeaponDamage(damage);
    }

    /** Takes the broken weapon away. The first spare that fits replaces it, otherwise combat mode ends. */
    public void breakWeapon(Predicate<ItemStack> fits) {
        if (!isInCastMode || weaponBroken) return;
        weaponBroken = true;
        hotbar[weaponSlot] = null;
        castingItem = null;
        // The server is still busy with the broken item and would clear the hand again
        Bukkit.getScheduler().runTask(plugin, () -> {
            weaponBroken = false;
            Player player = getPlayer();
            if (!isInCastMode || player == null) return;
            ItemStack spare = takeSpare(player, fits);
            if (spare == null) {
                player.sendMessage(Component.translatable("hecate.combat.weapon_broken"));
                switchCastMode(CombatModeReason.PLUGIN, false);
                return;
            }
            hotbar[weaponSlot] = spare;
            castingItem = spare.clone();
            castingManager.replaceWeapon(spare);
            player.sendMessage(Component.translatable("hecate.combat.weapon_replaced", spare.effectiveName()));
        });
    }

    /** The real hotbar is stored away during combat mode, the rest of the inventory is still in place. */
    private ItemStack takeSpare(Player player, Predicate<ItemStack> fits) {
        for (int slot = 0; slot < hotbar.length; slot++) {
            ItemStack item = hotbar[slot];
            if (item != null && !item.isEmpty() && fits.test(item)) {
                hotbar[slot] = null;
                return item;
            }
        }
        PlayerInventory inventory = player.getInventory();
        for (int slot = hotbar.length; slot < inventory.getStorageContents().length; slot++) {
            ItemStack item = inventory.getItem(slot);
            if (item != null && !item.isEmpty() && fits.test(item)) {
                ItemStack spare = item.clone();
                inventory.setItem(slot, null);
                return spare;
            }
        }
        return null;
    }

    /** How many of these items fit into the real hotbar while it is stored away during combat mode. */
    public int getStoredHotbarRoom(ItemStack stack) {
        int room = 0;
        for (int slot = 0; isInCastMode && slot < hotbar.length; slot++) {
            room += storedRoom(slot, stack);
        }
        return Math.min(room, stack.getAmount());
    }

    /** Puts as many of these items as fit into the hotbar that is stored away during combat mode, onto similar ones first. */
    public void addToStoredHotbar(ItemStack stack) {
        int left = getStoredHotbarRoom(stack);
        for (boolean empty : new boolean[]{false, true}) {
            for (int slot = 0; left > 0 && slot < hotbar.length; slot++) {
                ItemStack stored = hotbar[slot];
                if ((stored == null || stored.isEmpty()) != empty) continue;
                int moved = Math.min(left, storedRoom(slot, stack));
                if (moved <= 0) continue;
                if (empty) hotbar[slot] = stack.asQuantity(moved);
                else stored.add(moved);
                left -= moved;
            }
        }
    }

    private int storedRoom(int slot, ItemStack stack) {
        ItemStack stored = hotbar[slot];
        if (stored == null || stored.isEmpty()) {
            return weaponBroken && slot == weaponSlot ? 0 : stack.getMaxStackSize(); // A spare weapon is about to take this slot
        }
        return stored.isSimilar(stack) ? Math.max(0, stored.getMaxStackSize() - stored.getAmount()) : 0;
    }

    private void restoreStoredHands(Player player) {
        for (int i = 0; i < 9; i++) {
            player.getInventory().setItem(i, hotbar[i]);
        }
        player.getInventory().setItemInOffHand(offhandItem);
        shouldSaveHotbarSeparately = false;
        offhandItem = null;
        castingItem = null;
    }

    public void setScaledPvP(boolean scaledPvP) {
        if (castingManager != null) {
            castingManager.setScaledPvPMode(scaledPvP);
        }
    }

    public void setScaledPvP(boolean scaledPvP, int scaledLevel) {
        if (castingManager != null) {
            castingManager.setScaledPvPMode(scaledPvP, scaledLevel);
        }
    }

    public void setScaledLevel(boolean scaledLevelMode, int scaledLevel) {
        if (castingManager != null) {
            castingManager.setScaledLevelMode(scaledLevelMode, scaledLevel);
        }
    }


    public boolean isInCastMode() { return isInCastMode; }
    public void setSaveInventory(boolean saveInventory) { this.saveInventory = saveInventory; }
    public boolean shouldSaveInventory() { return saveInventory; }
    /** Takes the ultimate off the combat bar, or gives it back. Also works before the character first fights. */
    public void setUltimateLocked(boolean locked) {
        ultimateLocked = locked;
        if (castingManager != null) castingManager.setUltimateLocked(locked);
    }

    /** Leaves the action bar to someone else, or takes it back. Also works before the character first fights. */
    public void setHudHidden(boolean hidden) {
        hudHidden = hidden;
        if (castingManager != null) castingManager.setHudHidden(hidden);
    }

    public CharacterCastingManager getCastingManager() { return castingManager; }
    public UUID getCharacterID() { return characterID; }
    public HPlayer getHPlayer() { return hPlayer; }

    /**
     * @return the last known level of the character. Never waits, as this is asked on the main thread: until
     * {@link #loadLevel()} is through, it is the level of the last save.
     */
    public int getLevel() {
        // Not with every call, or a slow database would get one lookup per call
        if (!levelLoaded && levelRefreshing.compareAndSet(false, true)) {
            loadLevel().whenComplete((ignored, error) -> levelRefreshing.set(false));
        }
        return Math.max(1, level);
    }

    /** Reads the level from the experience in Tyche. Keeps the last known one if that fails. */
    public CompletableFuture<Integer> loadLevel() {
        return LevelUtil.getCharacterLevel(this).handle((resolved, error) -> {
            if (error == null) {
                setLevel(Math.max(1, resolved));
            } else {
                Hecate.log("Failed to resolve Tyche level for character " + characterID
                        + "; using last known level " + Math.max(1, level) + ": " + error.getMessage());
                levelLoaded = true; // The next call of this tries again, getLevel() does not
            }
            return Math.max(1, level);
        });
    }

    public String getClassId() { return classId; }
    public HClass getHClass() { return hClass; }
    public void setHClass(HClass hClass) {
        this.hClass = hClass;
        this.classId = hClass != null ? hClass.getId() : null;
    }
    public Traitline getTraitline() {
        if (traitline == null && hClass != null) {
            traitline = hClass.getStarterTraitline();
        }
        return traitline;
    }

    public void ensureUnlockedTraitline(int characterLevel) {
        if (hClass == null) {
            return;
        }
        if (traitline != null && hClass.getTraitlines().contains(traitline)) {
            return;
        }
        Traitline starter = hClass.getStarterTraitline();
        Hecate.log("Restoring starter discipline for character " + characterID
                + ": stored=" + traitlineId + ", level=" + characterLevel);
        traitline = starter;
        traitlineId = starter != null ? starter.getId() : null;
        selectedTraits = new Integer[]{-1, -1, -1};
    }

    public void setTraitline(Traitline traitline) {
        Player player = getPlayer();
        if (player != null && hPlayer.getSelectedCharacter() == this) {
            player.getActiveTraits().stream()
                    .map(SpellTrait::getData)
                    .distinct()
                    .toList()
                    .forEach(player::removeTrait);
        }
        this.traitline = traitline;
        this.traitlineId = traitline != null ? traitline.getId() : null;
    }

    public Timestamp getCreatedAt() { return createdAt; }
    public String getLockedBy() { return lockedBy; }
    public void setLockedBy(String lockedBy) { this.lockedBy = lockedBy; }
    public List<String> getSkills() { return skills; }
    public Integer[] getSelectedTraits() { return selectedTraits; }
    public Player getPlayer() { return hPlayer.getPlayer(); }
    public CompoundTag getPlayerDataNBT() { return playerData; }
    public String getGamemode() { return gamemode; }
    public void setGamemode(String gamemode) { this.gamemode = gamemode; }

    public void setLevel(int level) {
        int fixed = plugin.getCombatAlpha().level();
        this.level = fixed > 0 ? fixed : level;
        levelLoaded = true;
    }
    public void setSelectedTraits(Integer[] selectedTraits) { this.selectedTraits = selectedTraits; }


}
