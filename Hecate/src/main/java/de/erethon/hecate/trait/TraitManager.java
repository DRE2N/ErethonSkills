package de.erethon.hecate.trait;

import de.erethon.hecate.hint.Hint;
import de.erethon.hecate.hint.Hints;
import de.erethon.hecate.Hecate;
import de.erethon.hecate.casting.CharacterCastingManager;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.data.HCharacter;
import de.erethon.spellbook.api.TraitData;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Sound;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Trait slots, trials and picks. Each account has a file in plugins/Hecate/traits/. Trials and unlocks count for
 * all characters of the account, picks are kept per character.
 */
public final class TraitManager implements Listener {

    public enum Result { DONE, IN_COMBAT, SLOT_CLOSED, LOCKED }

    private final File folder;
    private final Map<UUID, TraitProfile> profiles = new ConcurrentHashMap<>();
    /** Profiles of players who just left, until their last save is on disk. */
    private final Map<UUID, TraitProfile> leaving = new ConcurrentHashMap<>();
    /** One writer thread keeps saves of the same player in order. */
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private TrialConfig config = TrialConfig.defaults();

    public TraitManager(@NotNull Hecate plugin) {
        folder = new File(plugin.getDataFolder(), "traits");
        folder.mkdirs();
    }

    public void apply(@NotNull TrialConfig config) {
        this.config = config;
    }

    public @NotNull TrialConfig getConfig() {
        return config;
    }

    public @NotNull TraitProfile profile(@NotNull UUID account) {
        return profiles.computeIfAbsent(account, this::load);
    }

    /* Slots */

    /** Whether every trait is open, on the whole server or because the character fights other players on equal terms. */
    public boolean hasAllTraits(@NotNull HCharacter character) {
        if (Hecate.getInstance().getCombatAlpha().allTraits()) return true;
        CharacterCastingManager casting = character.getCastingManager();
        return casting != null && casting.isScaledPvP();
    }

    /** @param level the level that counts for unlocks, see {@link CharacterCastingManager#getUnlockLevel} */
    public boolean isOpen(@NotNull HCharacter character, @NotNull Traitline discipline, @NotNull TraitSlot slot, int level) {
        Traitline.SlotOptions options = discipline.getTraitSlots().get(slot);
        return options != null && (hasAllTraits(character) || level >= options.level());
    }

    /** The trait in a slot, also while the slot is still closed. Null if the discipline has no options for it. */
    public @Nullable TraitData chosen(@NotNull UUID account, @NotNull HCharacter character,
                                      @NotNull Traitline discipline, @NotNull TraitSlot slot) {
        Traitline.SlotOptions options = discipline.getTraitSlots().get(slot);
        if (options == null) return null;
        String id = profile(account).chosen(character.getCharacterID(), discipline.getId(), slot, options.ids(), hasAllTraits(character));
        return options.traits().stream().filter(trait -> trait.getId().equals(id)).findFirst().orElse(null);
    }

    /** The traits a character fights with, one per open slot. */
    public @NotNull List<TraitData> active(@NotNull UUID account, @NotNull HCharacter character, int level) {
        List<TraitData> result = new ArrayList<>();
        Traitline discipline = character.getTraitline();
        if (discipline == null) return result;
        for (TraitSlot slot : TraitSlot.values()) {
            if (!isOpen(character, discipline, slot, level)) continue;
            TraitData trait = chosen(account, character, discipline, slot);
            if (trait != null) result.add(trait);
        }
        return result;
    }

    public @NotNull Result choose(@NotNull Player player, @NotNull HCharacter character, @NotNull Traitline discipline,
                                  @NotNull TraitSlot slot, @NotNull String trait, int level) {
        if (character.isInCastMode()) return Result.IN_COMBAT;
        if (!isOpen(character, discipline, slot, level)) return Result.SLOT_CLOSED;
        List<String> options = discipline.getTraitSlots().get(slot).ids();
        TraitProfile profile = profile(player.getUniqueId());
        boolean allTraits = hasAllTraits(character);
        if (!options.contains(trait) || !allTraits && !profile.isUnlocked(discipline.getId(), options, trait)) return Result.LOCKED;
        profile.choose(character.getCharacterID(), discipline.getId(), slot, trait, allTraits);
        save(player.getUniqueId(), profile);
        return Result.DONE;
    }

    /** Pays with one completed trial of the discipline. */
    public boolean unlock(@NotNull Player player, @NotNull Traitline discipline, @NotNull TraitSlot slot, @NotNull String trait) {
        Traitline.SlotOptions options = discipline.getTraitSlots().get(slot);
        TraitProfile profile = profile(player.getUniqueId());
        if (options == null || !profile.unlock(discipline.getId(), options.ids(), trait)) return false;
        save(player.getUniqueId(), profile);
        return true;
    }

    /* Trials */

    /**
     * Counts a trial for the discipline the player is using.
     * @return false if it already counted there, is unknown, or the discipline has no trait slots
     */
    public boolean completeTrial(@NotNull Player player, @NotNull String id) {
        TrialConfig.Trial trial = config.trials().get(id);
        if (trial == null) {
            Hecate.log("Trial '" + id + "' is not in trials.yml.");
            return false;
        }
        HCharacter character = Hecate.getInstance().getDatabaseManager().getCurrentCharacter(player);
        Traitline discipline = character == null ? null : character.getTraitline();
        if (discipline == null || discipline.getTraitSlots().isEmpty()) return false;
        boolean german = player.locale().getLanguage().equals("de");
        TraitProfile profile = profile(player.getUniqueId());
        if (!profile.complete(discipline.getId(), id)) {
            player.sendMessage(Component.text(german ? "Diese Prüfung hast du mit dieser Disziplin schon bestanden."
                    : "You have already passed this trial with this discipline.", NamedTextColor.GRAY));
            return false;
        }
        save(player.getUniqueId(), profile);
        player.sendMessage(Component.text(german ? "Prüfung bestanden: " : "Trial passed: ", NamedTextColor.GOLD)
                .append(Component.text(trial.name(german), NamedTextColor.WHITE)));
        Hecate.getInstance().getMasteryManager().awardPoint(player, "trial:" + id);
        player.sendMessage(Component.text(german ? "Du kannst jetzt einen Trait freischalten: /traits"
                : "You can now unlock a trait: /traits", NamedTextColor.GRAY));
        Hints.show(player, Hint.TRAITS);
        player.playSound(player.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.6f, 1.1f);
        return true;
    }

    /* Storage */

    private TraitProfile load(UUID account) {
        TraitProfile recent = leaving.remove(account);
        if (recent != null) return recent;
        File file = new File(folder, account + ".yml");
        return file.exists() ? TraitProfile.load(YamlConfiguration.loadConfiguration(file)) : new TraitProfile();
    }

    private void save(UUID account, TraitProfile profile) {
        String data = profile.save().saveToString();
        Path file = new File(folder, account + ".yml").toPath();
        io.execute(() -> {
            try {
                Path temporary = Files.createTempFile(folder.toPath(), "traits-", ".tmp");
                Files.writeString(temporary, data);
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                Hecate.log("Could not save traits of " + account + ": " + e.getMessage());
            }
        });
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID account = event.getPlayer().getUniqueId();
        TraitProfile profile = profiles.remove(account);
        if (profile == null) return;
        leaving.put(account, profile);
        io.execute(() -> leaving.remove(account, profile));
    }

    public void shutdown() {
        io.shutdown();
        try {
            if (!io.awaitTermination(5, TimeUnit.SECONDS)) Hecate.log("Some trait progress was not written in time.");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
