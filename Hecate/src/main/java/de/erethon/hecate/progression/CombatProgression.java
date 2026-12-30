package de.erethon.hecate.progression;

import de.erethon.hecate.Hecate;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.data.HCharacter;
import de.erethon.hecate.data.HPlayer;
import de.erethon.hecate.events.PlayerChangedGearSetEvent;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.jdbi.v3.core.Handle;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;

/** What players unlock on a server that only has combat. It belongs to the account. All methods are for the main thread. */
public final class CombatProgression {

    private final Hecate plugin;
    private final CombatPath path;

    public CombatProgression(@NotNull Hecate plugin, @NotNull CombatPath path) {
        this.plugin = plugin;
        this.path = path;
    }

    public @NotNull CombatPath path() {
        return path;
    }

    // -- Reading

    public static void createTable(@NotNull Handle handle) {
        handle.execute("CREATE TABLE IF NOT EXISTS combat_progress (player_id UUID, kind TEXT, id TEXT, value TEXT NOT NULL, "
                + "reached_at TIMESTAMPTZ NOT NULL DEFAULT NOW(), PRIMARY KEY (player_id, kind, id))");
    }

    public @NotNull CombatProgress empty() {
        return new CombatProgress(path);
    }

    /** Runs on a thread of the database. */
    public @NotNull CombatProgress load(@NotNull Handle handle, @NotNull UUID player) {
        CombatProgress progress = new CombatProgress(path);
        handle.createQuery("SELECT kind, id, value FROM combat_progress WHERE player_id = :player").bind("player", player).map((row, context) -> {
            progress.put(CombatProgress.Kind.valueOf(row.getString("kind")), row.getString("id"), row.getString("value"));
            return true;
        }).list();
        return progress;
    }

    /** @return the progress of a player who is online. Without anything unlocked if they are not. */
    public @NotNull CombatProgress of(@NotNull UUID player) {
        HPlayer hPlayer = plugin.getDatabaseManager().getHPlayer(player);
        CombatProgress progress = hPlayer == null ? null : hPlayer.getCombatProgress();
        return progress == null ? empty() : progress;
    }

    /** @return the dungeon that a player has to win before this one opens, or null if it is open */
    public @Nullable String missing(@NotNull Player player, @NotNull String dungeon) {
        return path.missing(of(player.getUniqueId()).steps(), dungeon);
    }

    // -- Changing

    /**
     * Notes a win, also for players who have already left.
     *
     * @return the steps that the win completes, on the main thread
     */
    public @NotNull CompletableFuture<List<CombatPath.Step>> won(@NotNull UUID player, @NotNull String dungeon, int level) {
        if (!path.enabled()) return CompletableFuture.completedFuture(List.of());
        HPlayer hPlayer = plugin.getDatabaseManager().getHPlayer(player);
        if (hPlayer != null && hPlayer.getCombatProgress() != null) {
            return CompletableFuture.completedFuture(complete(player, hPlayer.getCombatProgress(), dungeon, level));
        }
        return plugin.getDatabaseManager().withHandle(handle -> load(handle, player)).thenApplyAsync(
                progress -> complete(player, progress, dungeon, level), Bukkit.getScheduler().getMainThreadExecutor(plugin)).exceptionally(error -> {
            plugin.getLogger().warning("The win of " + player + " in " + dungeon + " could not be noted: " + error);
            return List.of();
        });
    }

    private List<CombatPath.Step> complete(UUID player, CombatProgress progress, String dungeon, int level) {
        List<CombatPath.Step> completed = path.completed(progress.steps(), dungeon, level);
        completed.forEach(step -> set(player, progress, CombatProgress.Kind.STEP, step.id(), ""));
        return completed;
    }

    /** @return whether the player had a choice left for it */
    public boolean unlock(@NotNull Player player, @NotNull Traitline discipline) {
        CombatProgress progress = of(player.getUniqueId());
        if (progress.owns(discipline) || progress.disciplineChoices() == 0) return false;
        set(player.getUniqueId(), progress, CombatProgress.Kind.DISCIPLINE, discipline.getId(), "");
        return true;
    }

    /** @return whether the player had a choice left for it */
    public boolean unlock(@NotNull Player player, @NotNull GearSet set) {
        CombatProgress progress = of(player.getUniqueId());
        if (progress.owns(set) || progress.gearChoices() == 0) return false;
        set(player.getUniqueId(), progress, CombatProgress.Kind.GEAR, set.key(), "");
        return true;
    }

    /** Remembers the equipment for a discipline, and changes it right away if the player uses that discipline. */
    public void choose(@NotNull Player player, @NotNull Traitline discipline, @NotNull GearSet set) {
        CombatProgress progress = of(player.getUniqueId());
        if (!progress.owns(set) || !progress.fits(set, discipline) || progress.gear(discipline) == set) return;
        set(player.getUniqueId(), progress, CombatProgress.Kind.LOADOUT, discipline.getId(), set.key());
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        if (character != null && character.getTraitline() == discipline) new PlayerChangedGearSetEvent(player, set).callEvent();
    }

    /** @return the equipment that the player should wear now */
    public @NotNull GearSet gear(@NotNull Player player) {
        HCharacter character = plugin.getDatabaseManager().getCurrentCharacter(player);
        return character == null || character.getTraitline() == null ? GearSet.BALANCED : of(player.getUniqueId()).gear(character.getTraitline());
    }

    /** Remembers the traits of a discipline, so that they are still there when the player comes back to it. */
    public void rememberTraits(@NotNull Player player, @NotNull Traitline discipline, @NotNull Integer[] traits) {
        set(player.getUniqueId(), of(player.getUniqueId()), CombatProgress.Kind.TRAITS, discipline.getId(), CombatProgress.write(traits));
    }

    // -- For the team

    /** Unlocks everything there is. */
    public void openAll(@NotNull Player player) {
        CombatProgress progress = of(player.getUniqueId());
        path.steps().forEach(step -> set(player.getUniqueId(), progress, CombatProgress.Kind.STEP, step.id(), ""));
        for (Traitline discipline : plugin.getTraitlines()) {
            if (!progress.owns(discipline)) set(player.getUniqueId(), progress, CombatProgress.Kind.DISCIPLINE, discipline.getId(), "");
        }
        for (GearSet set : GearSet.values()) {
            if (!progress.owns(set)) set(player.getUniqueId(), progress, CombatProgress.Kind.GEAR, set.key(), "");
        }
    }

    /** Puts the player back to the start of the path. */
    public void reset(@NotNull Player player) {
        CombatProgress progress = of(player.getUniqueId());
        progress.clear();
        save(player.getUniqueId(), progress, handle -> handle.execute("DELETE FROM combat_progress WHERE player_id = ?", player.getUniqueId()));
    }

    private void set(UUID player, CombatProgress progress, CombatProgress.Kind kind, String id, String value) {
        if (value.equals(progress.value(kind, id))) return;
        progress.put(kind, id, value);
        save(player, progress, handle -> handle.execute("INSERT INTO combat_progress (player_id, kind, id, value) VALUES (?, ?, ?, ?) "
                + "ON CONFLICT (player_id, kind, id) DO UPDATE SET value = EXCLUDED.value", player, kind.name(), id, value));
    }

    private void save(UUID player, CombatProgress progress, Consumer<Handle> write) {
        progress.save(() -> plugin.getDatabaseManager().withHandle(handle -> {
            write.accept(handle);
            return (Void) null;
        }).exceptionally(error -> {
            plugin.getLogger().warning("The combat progress of " + player + " could not be saved: " + error);
            return null;
        }));
    }
}
