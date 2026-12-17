package de.erethon.hecate.mastery;

import de.erethon.hecate.hint.Hint;
import de.erethon.hecate.hint.Hints;
import de.erethon.hecate.Hecate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.permissions.PermissionAttachment;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Account-wide mastery progress. Each player has a file in plugins/Hecate/masteries/ holding the XP gathered per
 * track and the unlocked masteries. Unlocked masteries grant {@code hecate.mastery.<id>} (or the configured
 * permission) while the player is online.
 */
public class MasteryManager {

    /** Lets other plugins forbid summoning or riding a mastery mount, e.g. inside contested war regions. */
    @FunctionalInterface
    public interface MountBlocker {
        /** @return a reason shown to the player, or null if the mount is allowed here */
        @Nullable Component check(@NotNull Player player);
    }

    /** Lets other plugins forbid a movement ability where the player stands, e.g. inside contested war regions. */
    @FunctionalInterface
    public interface MovementBlocker {
        /** @return a reason shown to the player, or null if the ability is allowed here */
        @Nullable Component check(@NotNull Player player, @NotNull MasteryConfig.Effect effect);
    }

    public static final class Profile {
        final Map<String, Long> xp = new HashMap<>();
        final Set<String> legacyRanks = new LinkedHashSet<>();
        final Set<String> claims = new LinkedHashSet<>();
        final Set<String> unlocked = new LinkedHashSet<>();
        final Set<String> looks = new LinkedHashSet<>();
        final Map<TravelLookConfig.Kind, String> worn = new java.util.EnumMap<>(TravelLookConfig.Kind.class);

        public long xp(@NotNull String track) {
            return xp.getOrDefault(track, 0L);
        }

        public boolean has(@NotNull String mastery) {
            return unlocked.contains(mastery);
        }
    }

    private final Hecate plugin;
    private final File folder;
    private final Map<UUID, Profile> pending = new ConcurrentHashMap<>();
    private final Map<UUID, Profile> profiles = new ConcurrentHashMap<>();
    private final Map<UUID, PermissionAttachment> attachments = new HashMap<>();
    private final List<MovementBlocker> movementBlockers = new CopyOnWriteArrayList<>();
    private MasteryConfig config = MasteryConfig.defaults();
    MountTraining training = new MountTraining(config);
    /** One writer thread keeps saves of the same player in order. */
    private final java.util.concurrent.ExecutorService io = java.util.concurrent.Executors.newSingleThreadExecutor();

    public MasteryManager(@NotNull Hecate plugin) {
        this.plugin = plugin;
        this.folder = new File(plugin.getDataFolder(), "masteries");
        folder.mkdirs();
    }

    public void apply(@NotNull MasteryConfig config) {
        this.config = config;
        training = new MountTraining(config);
        for (Player player : Bukkit.getOnlinePlayers()) {
            refreshPermissions(player);
        }
        // Worlds from world managers may load after this plugin, so check once the server is running.
        Bukkit.getScheduler().runTask(plugin, () -> {
            for (MasteryConfig.Track track : config.tracks().values()) {
                for (String world : track.worlds()) {
                    if (Bukkit.getWorld(world) == null) {
                        Hecate.log("masteries.yml: track '" + track.id() + "' lists world '" + world + "', which is not loaded. XP there goes to the default track.");
                    }
                }
            }
        });
    }

    public @NotNull MasteryConfig getConfig() {
        return config;
    }

    public boolean isEnabled() {
        return config.enabled();
    }

    public void registerMountBlocker(@NotNull MountBlocker blocker) {
        movementBlockers.add((player, effect) -> effect == MasteryConfig.Effect.MOUNT ? blocker.check(player) : null);
    }

    public void registerMovementBlocker(@NotNull MovementBlocker blocker) {
        movementBlockers.add(blocker);
    }

    public @Nullable Component mountBlockReason(@NotNull Player player) {
        return blockReason(player, MasteryConfig.Effect.MOUNT);
    }

    public @Nullable Component blockReason(@NotNull Player player, @NotNull MasteryConfig.Effect effect) {
        for (MovementBlocker blocker : movementBlockers) {
            Component reason = blocker.check(player, effect);
            if (reason != null) {
                return reason;
            }
        }
        return null;
    }

    // Progress

    public @NotNull Profile profile(@NotNull UUID player) {
        return profiles.computeIfAbsent(player, this::load);
    }

    public boolean has(@NotNull Player player, @NotNull String mastery) {
        return config.enabled() && config.masteries().containsKey(mastery) && profile(player.getUniqueId()).has(mastery);
    }

    public boolean hasEffect(@NotNull Player player, @NotNull MasteryConfig.Effect effect) {
        if (!config.enabled()) {
            return false;
        }
        Profile profile = profile(player.getUniqueId());
        for (MasteryConfig.Mastery mastery : config.masteries().values()) {
            if (mastery.effect() == effect && profile.has(mastery.id())) {
                return true;
            }
        }
        return false;
    }

    public long earnedPoints(@NotNull Profile profile, @NotNull String track) {
        return profile.xp(track) / config.xpPerPoint()
                + (track.equals(config.defaultTrack()) ? profile.claims.size() : 0);
    }

    /** Stable reward keys are shared across characters, independent of XP conversion rates. */
    public boolean awardPoint(Player player, String source) {
        if (!isEnabled() || source.isBlank()) return false;
        Profile profile = profile(player.getUniqueId());
        if (!profile.claims.add(source)) return false;
        save(player.getUniqueId(), profile);
        player.sendMessage(Component.text(player.locale().getLanguage().equals("de")
                ? "+1 Meisterschaftspunkt (/mastery)" : "+1 mastery point (/mastery)", NamedTextColor.GOLD));
        Hints.show(player, Hint.MASTERY);
        return true;
    }

    public long spentPoints(@NotNull Profile profile, @NotNull String track) {
        long spent = 0;
        for (String id : profile.unlocked) {
            if (profile.legacyRanks.contains(id)) continue;
            MasteryConfig.Mastery mastery = config.masteries().get(id);
            if (mastery != null && mastery.track().equals(track)) {
                spent += mastery.cost();
            }
        }
        return spent;
    }

    public long availablePoints(@NotNull Profile profile, @NotNull String track) {
        return Math.max(0, earnedPoints(profile, track) - spentPoints(profile, track));
    }

    /** XP a character earned beyond the level cap. Goes to the track of the world the player stands in. */
    public void grantOverflowXp(@NotNull Player player, long amount) {
        if (!config.enabled() || amount <= 0 || !player.isOnline()) {
            return;
        }
        MasteryConfig.Track track = config.trackForWorld(player.getWorld().getName());
        if (track == null) {
            return;
        }
        Profile profile = profile(player.getUniqueId());
        long before = earnedPoints(profile, track.id());
        profile.xp.merge(track.id(), amount, Long::sum);
        long after = earnedPoints(profile, track.id());
        save(player.getUniqueId(), profile);
        if (after > before) {
            boolean german = player.locale().getLanguage().equals("de");
            String where = config.tracks().size() == 1 ? "" : ": " + track.name().get(player.locale());
            player.sendMessage(Component.text(german
                    ? "Meisterschaftspunkt erhalten" + where + " (/mastery)"
                    : "Mastery point earned" + where + " (/mastery)", NamedTextColor.GOLD));
            Hints.show(player, Hint.MASTERY);
            if (complete(profile, track.id())) {
                new de.erethon.hecate.events.MasteryOverflowEvent(player, (int) (after - before)).callEvent();
            }
        }
    }

    /** True once every visible mastery of the track is unlocked. */
    public boolean complete(@NotNull Profile profile, @NotNull String track) {
        return config.masteries().values().stream()
                .filter(mastery -> !mastery.hidden() && mastery.track().equals(track))
                .allMatch(mastery -> profile.has(mastery.id()));
    }

    /** Adds track XP directly, for quests or admins. */
    public void addTrackXp(@NotNull UUID player, @NotNull String track, long amount) {
        Profile profile = profile(player);
        profile.xp.merge(track, amount, Long::sum);
        save(player, profile);
    }

    public enum UnlockResult { OK, DISABLED, UNKNOWN, ALREADY, MISSING_REQUIREMENT, NOT_ENOUGH_POINTS }

    public @NotNull UnlockResult canUnlock(@NotNull Player player, @NotNull String id) {
        if (!config.enabled()) {
            return UnlockResult.DISABLED;
        }
        MasteryConfig.Mastery mastery = config.masteries().get(id);
        Profile profile = profile(player.getUniqueId());
        if (mastery == null || mastery.hidden() && !profile.has(id)) {
            return UnlockResult.UNKNOWN;
        }
        if (profile.has(id)) {
            return UnlockResult.ALREADY;
        }
        for (String required : mastery.requires()) {
            if (!profile.has(required)) {
                return UnlockResult.MISSING_REQUIREMENT;
            }
        }
        if (availablePoints(profile, mastery.track()) < mastery.cost()) {
            return UnlockResult.NOT_ENOUGH_POINTS;
        }
        return UnlockResult.OK;
    }

    public @NotNull UnlockResult unlock(@NotNull Player player, @NotNull String id) {
        UnlockResult result = canUnlock(player, id);
        if (result != UnlockResult.OK) {
            return result;
        }
        Profile profile = profile(player.getUniqueId());
        profile.unlocked.add(id);
        save(player.getUniqueId(), profile);
        refreshPermissions(player);
        return UnlockResult.OK;
    }

    /** Admin reset of one mastery; the points become free again. */
    public boolean revoke(@NotNull Player player, @NotNull String id) {
        Profile profile = profile(player.getUniqueId());
        boolean removed = profile.unlocked.remove(id);
        if (removed) {
            while (profile.unlocked.removeIf(key -> {
                MasteryConfig.Mastery step = config.masteries().get(key);
                return step != null && !profile.unlocked.containsAll(step.requires());
            })) {
                // Refund the rest of the line, even when stored out of order.
            }
            profile.legacyRanks.retainAll(profile.unlocked);
            save(player.getUniqueId(), profile);
            refreshPermissions(player);
        }
        return removed;
    }

    public static @NotNull String permission(@NotNull MasteryConfig.Mastery mastery) {
        return mastery.permission().isBlank() ? "hecate.mastery." + mastery.id() : mastery.permission();
    }

    public void refreshPermissions(@NotNull Player player) {
        PermissionAttachment old = attachments.remove(player.getUniqueId());
        if (old != null) {
            try {
                player.removeAttachment(old);
            } catch (IllegalArgumentException ignored) {
                // Already gone with a previous session.
            }
        }
        if (!config.enabled()) {
            return;
        }
        Profile profile = profile(player.getUniqueId());
        PermissionAttachment attachment = null;
        for (MasteryConfig.Mastery mastery : config.masteries().values()) {
            if (profile.has(mastery.id())) {
                if (attachment == null) {
                    attachment = player.addAttachment(plugin);
                }
                attachment.setPermission(permission(mastery), true);
            }
        }
        if (attachment != null) {
            attachments.put(player.getUniqueId(), attachment);
        }
    }

    public void unload(@NotNull Player player) {
        PermissionAttachment attachment = attachments.remove(player.getUniqueId());
        if (attachment != null) {
            try {
                player.removeAttachment(attachment);
            } catch (IllegalArgumentException ignored) {
                // Player already left.
            }
        }
        UUID id = player.getUniqueId();
        Profile leaving = profiles.remove(id);
        if (leaving != null) {
            // Keep this snapshot available to immediate reconnects until pending writes finish.
            pending.put(id, leaving);
            io.execute(() -> pending.remove(id, leaving));
        }
    }

    public void shutdown() {
        io.shutdown();
        try {
            io.awaitTermination(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    // Storage

    private @NotNull Profile load(@NotNull UUID player) {
        Profile profile = new Profile();
        Profile previous = pending.remove(player);
        if (previous != null) {
            profile.xp.putAll(previous.xp);
            profile.legacyRanks.addAll(previous.legacyRanks);
            profile.claims.addAll(previous.claims);
            profile.unlocked.addAll(previous.unlocked);
            profile.looks.addAll(previous.looks);
            profile.worn.putAll(previous.worn);
            return profile;
        }
        File file = new File(folder, player + ".yml");
        if (!file.exists()) {
            return profile;
        }
        YamlConfiguration yaml = YamlConfiguration.loadConfiguration(file);
        var xp = yaml.getConfigurationSection("xp");
        if (xp != null) {
            for (String track : xp.getKeys(false)) {
                profile.xp.put(track, xp.getLong(track));
            }
        }
        profile.claims.addAll(yaml.getStringList("claims"));
        profile.unlocked.addAll(yaml.getStringList("unlocked"));
        profile.legacyRanks.addAll(yaml.getStringList("legacyRanks"));
        training.migrate(yaml, profile);
        profile.looks.addAll(yaml.getStringList("looks"));
        for (TravelLookConfig.Kind kind : TravelLookConfig.Kind.values()) {
            String look = yaml.getString("worn." + kind);
            if (look != null) profile.worn.put(kind, look);
        }
        return profile;
    }

    void save(@NotNull UUID player, @NotNull Profile profile) {
        YamlConfiguration yaml = new YamlConfiguration();
        profile.xp.forEach((track, value) -> yaml.set("xp." + track, value));
        if (!profile.legacyRanks.isEmpty()) yaml.set("legacyRanks", List.copyOf(profile.legacyRanks));
        yaml.set("claims", List.copyOf(profile.claims));
        yaml.set("unlocked", List.copyOf(profile.unlocked));
        yaml.set("looks", List.copyOf(profile.looks));
        profile.worn.forEach((kind, look) -> yaml.set("worn." + kind, look));
        String data = yaml.saveToString();
        File file = new File(folder, player + ".yml");
        io.execute(() -> {
            try {
                var temporary = java.nio.file.Files.createTempFile(folder.toPath(), "masteries-", ".tmp");
                java.nio.file.Files.writeString(temporary, data);
                java.nio.file.Files.move(temporary, file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                Hecate.log("Could not save masteries of " + player + ": " + e.getMessage());
            }
        });
    }
}
