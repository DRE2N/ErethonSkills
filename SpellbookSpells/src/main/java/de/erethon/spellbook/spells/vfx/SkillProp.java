package de.erethon.spellbook.spells.vfx;

import com.magmaguy.freeminecraftmodels.customentity.ModeledEntity;
import de.erethon.spellbook.Spellbook;
import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A model of Daedalus that belongs to a skill. Skills get it from {@code model(...)}, which also ticks it and lets it go
 * in the end. If the model is missing, nothing is shown and everything else of the skill goes on.
 * <p>
 * A model with the animation "spawn" begins with it, and goes away with "death". It looks along the yaw of its place,
 * or wherever it is turned to.
 */
public final class SkillProp {

    private static final int AUDIENCE_TICKS = 10;
    private static final int SIGHT = 128;
    /** A model is as much work for a client as dozens of small displays. */
    private static final int MOST_PER_VIEWER = 24;

    /** How many models each player sees right now. */
    private static final Map<UUID, Integer> SEEN = new HashMap<>();

    private final SkillLook look;
    private final @Nullable LivingEntity hiddenFrom;
    private final @Nullable Player onlyFor;
    /** Who may see it. The threads of Daedalus ask for it, but only the main thread can find out. */
    private volatile Set<UUID> audience = Set.of();
    private final @Nullable ModelProp prop;
    private int age;
    private boolean over;

    private SkillProp(String id, Location place, double size, SkillLook look, @Nullable LivingEntity hiddenFrom, @Nullable Player onlyFor) {
        this.look = look;
        this.hiddenFrom = hiddenFrom;
        this.onlyFor = onlyFor;
        gather(place);
        prop = ModelProp.show(id, place, size, () -> new ModeledEntity(id, place.clone()) {
            @Override
            public boolean isShownTo(Player player) {
                return audience.contains(player.getUniqueId());
            }

            @Override
            public boolean isHiddenByBlocks() {
                return false;
            }

            @Override
            public boolean isCulled() {
                return false;
            }
        });
    }

    /** @param hiddenFrom somebody whose view it would block, usually the caster */
    public static @NotNull SkillProp show(@NotNull SkillLook look, @NotNull String id, @NotNull Location place, double size, @Nullable LivingEntity hiddenFrom) {
        return new SkillProp(id, place, size, look, hiddenFrom, null);
    }

    /** For signs that only help one player, such as the count of their hits on an enemy. */
    public static @NotNull SkillProp showTo(@NotNull Player viewer, @NotNull String id, @NotNull Location place, double size) {
        return new SkillProp(id, place, size, new SkillLook(viewer, false), null, viewer);
    }

    private void gather(Location place) {
        Set<UUID> seen = new HashSet<>();
        for (Player viewer : place.getWorld().getPlayers()) {
            if (viewer == hiddenFrom || onlyFor != null && viewer != onlyFor || !SkillVfx.availableTo(viewer) || viewer.getLocation().distanceSquared(place) > SIGHT * SIGHT) continue;
            if (look.isFor(viewer) && (audience.contains(viewer.getUniqueId()) || hasRoom(viewer))) seen.add(viewer.getUniqueId());
        }
        setAudience(seen);
    }

    /** Nobody misses their own models and those of enemies. */
    private boolean hasRoom(Player viewer) {
        return look.caster() == viewer || !Spellbook.isAlly(look.caster(), viewer)
                || SEEN.getOrDefault(viewer.getUniqueId(), 0) < DisplayBudget.Rank.ALLIED.of(MOST_PER_VIEWER);
    }

    private void setAudience(Set<UUID> next) {
        for (UUID viewer : audience) if (!next.contains(viewer)) SEEN.computeIfPresent(viewer, (id, count) -> count > 1 ? count - 1 : null);
        for (UUID viewer : next) if (!audience.contains(viewer)) SEEN.merge(viewer, 1, Integer::sum);
        audience = next;
    }

    /** Whoever sees it still sees how it goes away, but it makes room for others. */
    private void makeRoom() {
        if (over) return;
        over = true;
        for (UUID viewer : audience) SEEN.computeIfPresent(viewer, (id, count) -> count > 1 ? count - 1 : null);
    }

    /** Moves once and stays in another animation afterwards, for example "idle". */
    public void play(@NotNull String animation, int ticks, @NotNull String then) {
        if (prop != null) prop.play(animation, ticks, then);
    }

    /** It repeats this from now on. */
    public void pose(@NotNull String animation) {
        if (prop != null) prop.pose(animation);
    }

    public void resize(double size) {
        if (prop != null) prop.resize(size);
    }

    /** Also turns it by the yaw of the place, unless it was turned to something else. */
    public void move(@NotNull Location place) {
        if (prop != null) prop.move(place);
    }

    /** Lets its front look along a direction. Its upper side stays up. */
    public void turn(@NotNull Vector way) {
        turn(way, 0);
    }

    /** @param roll turns it around the direction, in radians */
    public void turn(@NotNull Vector way, double roll) {
        double flat = Math.hypot(way.getX(), way.getZ());
        float yaw = flat < 1e-4 ? 0 : (float) Math.atan2(way.getX(), way.getZ());
        turn(new Quaternionf().rotationYXZ(yaw, (float) -Math.atan2(way.getY(), flat), (float) roll));
    }

    /** @param rotation turns it from looking along +Z */
    public void turn(@NotNull Quaternionf rotation) {
        if (prop != null) prop.turn(rotation);
    }

    /**
     * Puts an item in place of a bone, such as {@link HeldWeapon#of}. The grip sits on the pivot of the bone and the blade
     * points up from there. Without an item the bone stays as it was built.
     *
     * @param size 1 is as large as in the hand, on top of the size of the model
     */
    public void wield(@NotNull String bone, @Nullable ItemStack item, double size) {
        if (prop != null && item != null) prop.showItem(bone, item, size);
    }

    /** Takes a bone off, together with everything that hangs on it. */
    public void hide(@NotNull String bone) {
        if (prop != null) prop.hide(bone);
    }

    public void show(@NotNull String bone) {
        if (prop != null) prop.show(bone);
    }

    /** @return whether it is still there */
    public boolean tick() {
        if (prop == null || over) return false;
        if (++age % AUDIENCE_TICKS == 0) gather(prop.place());
        if (prop.tick()) return true;
        makeRoom();
        return false;
    }

    /** Goes away with the animation "death". */
    public void end() {
        if (over) return;
        makeRoom();
        if (prop != null) prop.end();
    }

    /** Goes away at once. */
    public void remove() {
        makeRoom();
        if (prop != null) prop.remove();
    }
}
