package de.erethon.hecate.progression;

import de.erethon.hecate.classes.Traitline;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;
import java.util.stream.Collectors;

/** How far an account is on the {@link CombatPath}. Only {@link CombatProgression} changes it, on the main thread. */
public final class CombatProgress {

    /** The kinds of rows in the database. */
    enum Kind {
        /** A completed step of the path. */
        STEP,
        DISCIPLINE,
        GEAR,
        /** The equipment for a discipline. */
        LOADOUT,
        /** The traits a player had with a discipline. */
        TRAITS
    }

    private final CombatPath path;
    private final Map<Kind, Map<String, String>> rows = new EnumMap<>(Kind.class);
    /** Keeps the order in which changes are saved. */
    private CompletableFuture<Void> saved = CompletableFuture.completedFuture(null);

    CombatProgress(@NotNull CombatPath path) {
        this.path = path;
        clear();
    }

    /** @return done as soon as every change so far is in the database */
    public @NotNull CompletableFuture<Void> saved() {
        return saved;
    }

    void save(Supplier<CompletableFuture<Void>> write) {
        saved = saved.thenCompose(ignored -> write.get());
    }

    void put(Kind kind, String id, String value) {
        rows.get(kind).put(id, value);
    }

    void clear() {
        for (Kind kind : Kind.values()) rows.put(kind, new HashMap<>());
    }

    @Nullable String value(Kind kind, String id) {
        return rows.get(kind).get(id);
    }

    /** @return the ids of the steps that are done */
    public @NotNull Set<String> steps() {
        return Set.copyOf(rows.get(Kind.STEP).keySet());
    }

    public boolean owns(@NotNull Traitline discipline) {
        return owns(discipline.getId());
    }

    boolean owns(String discipline) {
        return !path.enabled() || path.starters().contains(discipline) || rows.get(Kind.DISCIPLINE).containsKey(discipline);
    }

    public boolean owns(@NotNull GearSet set) {
        return !path.enabled() || set == GearSet.BALANCED || rows.get(Kind.GEAR).containsKey(set.key());
    }

    public boolean fits(@NotNull GearSet set, @NotNull Traitline discipline) {
        return set != GearSet.HEALER || path.healers().contains(discipline.getId());
    }

    /** @return how many disciplines the player may still unlock */
    public int disciplineChoices() {
        return choices(Kind.DISCIPLINE, CombatPath.Step::disciplines);
    }

    /** @return how many sets of equipment the player may still unlock, never more than there are */
    public int gearChoices() {
        long locked = Arrays.stream(GearSet.values()).filter(set -> !owns(set)).count();
        return (int) Math.min(locked, choices(Kind.GEAR, CombatPath.Step::gear));
    }

    private int choices(Kind kind, ToIntFunction<CombatPath.Step> reward) {
        Collection<String> done = rows.get(Kind.STEP).keySet();
        int earned = path.steps().stream().filter(step -> done.contains(step.id())).mapToInt(reward).sum();
        return Math.max(0, earned - rows.get(kind).size());
    }

    /** @return the equipment for a discipline. The balanced one if the chosen one is not available any more. */
    public @NotNull GearSet gear(@NotNull Traitline discipline) {
        String chosen = value(Kind.LOADOUT, discipline.getId());
        GearSet set = chosen == null ? null : GearSet.byKey(chosen);
        return set == null || !owns(set) || !fits(set, discipline) ? GearSet.BALANCED : set;
    }

    /** @return the traits that the player had with a discipline, none if they never used it */
    public @NotNull Integer[] traits(@NotNull Traitline discipline) {
        String chosen = value(Kind.TRAITS, discipline.getId());
        if (chosen == null) return new Integer[]{-1, -1, -1};
        return Arrays.stream(chosen.split(",")).map(Integer::valueOf).toArray(Integer[]::new);
    }

    static @NotNull String write(@NotNull Integer[] traits) {
        return Arrays.stream(traits).map(trait -> String.valueOf(trait == null ? -1 : trait)).collect(Collectors.joining(","));
    }
}
