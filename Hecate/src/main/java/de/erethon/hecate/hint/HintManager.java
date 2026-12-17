package de.erethon.hecate.hint;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.data.HCharacter;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Shows each hint once per account. Progress is kept in plugins/Hecate/hints/ together with whether the account
 * has finished the tutorial, so later characters skip both.
 */
public final class HintManager {

    private final Hecate plugin;
    private final File folder;
    private final Map<UUID, HintProfile> profiles = new ConcurrentHashMap<>();
    private final Map<UUID, HintProfile> pending = new ConcurrentHashMap<>();
    private final Map<UUID, HintQueue> queues = new HashMap<>();
    /** One writer thread keeps saves of the same player in order. */
    private final ExecutorService io = Executors.newSingleThreadExecutor();

    public HintManager(@NotNull Hecate plugin) {
        this.plugin = plugin;
        folder = new File(plugin.getDataFolder(), "hints");
        folder.mkdirs();
        Bukkit.getScheduler().runTaskTimer(plugin, this::tick, 20, 20);
    }

    /** Queues the hint if this account has not seen it. May be called from any thread. */
    public void show(@NotNull Player player, @NotNull Hint hint) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> show(player, hint));
            return;
        }
        if (!player.isOnline()) {
            return;
        }
        HintProfile profile = profile(player.getUniqueId());
        if (profile.isEnabled() && !profile.hasSeen(hint)) {
            queues.computeIfAbsent(player.getUniqueId(), id -> new HintQueue()).offer(hint, second());
        }
    }

    /** Shows the hint even if the account knows it or has hints switched off, for changes that can cost the player something. */
    public void warn(@NotNull Player player, @NotNull Hint hint) {
        HintProfile profile = profile(player.getUniqueId());
        if (profile.markSeen(hint)) {
            save(player.getUniqueId(), profile);
        }
        send(player, hint);
    }

    /** The player found out without help, so the hint would only be noise. May be called from any thread. */
    public void learned(@NotNull Player player, @NotNull Hint hint) {
        if (!Bukkit.isPrimaryThread()) {
            Bukkit.getScheduler().runTask(plugin, () -> learned(player, hint));
            return;
        }
        if (!player.isOnline()) {
            return;
        }
        HintQueue queue = queues.get(player.getUniqueId());
        if (queue != null) {
            queue.remove(hint);
        }
        HintProfile profile = profile(player.getUniqueId());
        if (profile.markSeen(hint)) {
            save(player.getUniqueId(), profile);
        }
    }

    private void tick() {
        long second = second();
        queues.entrySet().removeIf(entry -> {
            HintQueue queue = entry.getValue();
            Player player = Bukkit.getPlayer(entry.getKey());
            if (player == null || queue.isFinished(second)) {
                return true;
            }
            HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
            if (character == null || player.isDead()) {
                return false;
            }
            Hint hint = queue.poll(second, character.isInCastMode());
            if (hint != null) {
                display(player, hint);
            }
            return false;
        });
    }

    private void display(Player player, Hint hint) {
        HintProfile profile = profile(player.getUniqueId());
        if (!profile.isEnabled() || !profile.markSeen(hint)) {
            return;
        }
        save(player.getUniqueId(), profile);
        send(player, hint);
    }

    private static void send(Player player, Hint hint) {
        player.sendMessage(message(player, hint));
        player.playSound(player.getLocation(), Sound.BLOCK_NOTE_BLOCK_CHIME, 0.7f, 1.2f);
    }

    private static Component message(Player player, Hint hint) {
        boolean german = player.locale().getLanguage().equals("de");
        Component hover = hint.title(player.locale()).colorIfAbsent(NamedTextColor.GOLD);
        for (Component line : hint.details(player.locale())) {
            hover = hover.append(Component.newline()).append(line.colorIfAbsent(NamedTextColor.GRAY));
        }
        return Component.text()
                .append(Component.text("? ", NamedTextColor.LIGHT_PURPLE, TextDecoration.BOLD))
                .append(Component.text("| ", NamedTextColor.DARK_GRAY))
                .append(hint.summary(player.locale()).colorIfAbsent(NamedTextColor.WHITE))
                .append(Component.text(german ? " [mehr]" : " [more]", NamedTextColor.LIGHT_PURPLE))
                .hoverEvent(HoverEvent.showText(hover))
                .clickEvent(ClickEvent.runCommand("/hints " + hint.id()))
                .build();
    }

    private static long second() {
        return Bukkit.getCurrentTick() / 20;
    }

    public void setEnabled(@NotNull Player player, boolean enabled) {
        HintProfile profile = profile(player.getUniqueId());
        profile.setEnabled(enabled);
        if (!enabled) {
            queues.remove(player.getUniqueId());
        }
        save(player.getUniqueId(), profile);
    }

    /** Makes the account see every hint and the tutorial again. */
    public void reset(@NotNull Player player) {
        HintProfile profile = profile(player.getUniqueId());
        profile.forgetHints();
        profile.setEnabled(true);
        profile.setTutorialDone(false);
        save(player.getUniqueId(), profile);
    }

    public boolean isTutorialDone(@NotNull UUID player) {
        return profile(player).isTutorialDone();
    }

    public void completeTutorial(@NotNull UUID player) {
        HintProfile profile = profile(player);
        if (!profile.isTutorialDone()) {
            profile.setTutorialDone(true);
            save(player, profile);
        }
    }

    // Storage

    public @NotNull HintProfile profile(@NotNull UUID player) {
        return profiles.computeIfAbsent(player, this::load);
    }

    void unload(UUID player) {
        queues.remove(player);
        HintProfile leaving = profiles.remove(player);
        if (leaving != null) {
            // Immediate reconnects use this snapshot until pending writes finish.
            pending.put(player, leaving);
            io.execute(() -> pending.remove(player, leaving));
        }
    }

    private HintProfile load(UUID player) {
        HintProfile profile = new HintProfile();
        HintProfile previous = pending.remove(player);
        if (previous != null) {
            profile.copyFrom(previous);
            return profile;
        }
        File file = file(player);
        if (file.isFile()) {
            profile.read(YamlConfiguration.loadConfiguration(file));
        }
        return profile;
    }

    private void save(UUID player, HintProfile profile) {
        String data = profile.write().saveToString();
        Path target = file(player).toPath();
        io.execute(() -> {
            try {
                Path temporary = Files.createTempFile(folder.toPath(), "hints-", ".tmp");
                Files.writeString(temporary, data);
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                Hecate.log("Could not save hints of " + player + ": " + e.getMessage());
            }
        });
    }

    private File file(UUID player) {
        return new File(folder, player + ".yml");
    }

    public void shutdown() {
        io.shutdown();
        try {
            io.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
