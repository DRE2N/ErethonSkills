package de.erethon.hecate.mastery;

import de.erethon.hecate.mastery.MasteryConfig.Effect;
import de.erethon.spellbook.spells.vfx.PlainParticles;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Color;
import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Sound;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.Player;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Pulls players to marked anchors. Started and released with the jump key, like every other ability in the air. */
final class Grapple {

    static final double RANGE = 32;
    static final double ARRIVED = 1.9;
    static final int MAX_TICKS = 80;
    private static final int STALL_TICKS = 10;
    /** Ticks between two calls of {@link #showAim} and of {@link #showAnchors}. */
    static final int AIM_GAP = 5;
    static final int ANCHOR_GAP = 20;
    private static final float ROPE_WIDTH = 0.18f;
    private static final Particle.DustOptions ROPE = new Particle.DustOptions(Color.fromRGB(0xB08D57), 0.7f);

    private static final class Pull {
        final Location anchor;
        final boolean swing;
        Vector last;
        Vector velocity = new Vector();
        double nearest = Double.MAX_VALUE;
        int ticks;
        int stalled;
        /** For those with the resource pack. */
        ItemDisplay rope;

        Pull(Location anchor, boolean swing, Vector from) {
            this.anchor = anchor;
            this.swing = swing;
            this.last = from;
        }
    }

    private final MasteryManager manager;
    private final TravelPlaces places;
    private final Map<UUID, Pull> pulls = new HashMap<>();
    /** Players who already used an anchor since they last stood on the ground. */
    private final Set<UUID> used = new HashSet<>();

    Grapple(@NotNull MasteryManager manager, @NotNull TravelPlaces places) {
        this.manager = manager;
        this.places = places;
    }

    boolean isPulling(@NotNull UUID player) {
        return pulls.containsKey(player);
    }

    /** @return whether the jump press was meant for an anchor */
    boolean tryStart(@NotNull Player player) {
        if (places.anchors().isEmpty() || !mayUse(player)) {
            return false;
        }
        Location anchor = aimed(player);
        if (anchor == null) {
            return false;
        }
        Component blocked = manager.blockReason(player, Effect.GRAPPLE);
        if (blocked != null) {
            player.sendActionBar(blocked.color(NamedTextColor.RED));
            return true;
        }
        used.add(player.getUniqueId());
        pulls.put(player.getUniqueId(), new Pull(anchor, manager.hasEffect(player, Effect.GRAPPLE_SWING), player.getLocation().toVector()));
        player.getWorld().playSound(player.getLocation(), Sound.ITEM_CROSSBOW_SHOOT, SoundCategory.PLAYERS, 0.7f, 0.7f);
        player.getWorld().playSound(anchor, Sound.BLOCK_CHAIN_PLACE, SoundCategory.PLAYERS, 1, 0.8f);
        return true;
    }

    /** One anchor per jump, from the ground. Sky Hook also works in a glide and from anchor to anchor. */
    private boolean mayUse(Player player) {
        if (!manager.hasEffect(player, Effect.GRAPPLE)) {
            return false;
        }
        return !player.isGliding() && !used.contains(player.getUniqueId()) || manager.hasEffect(player, Effect.SKY_HOOK);
    }

    /** Jump during the pull lets go of the rope. Without Swing the rope holds until the anchor. */
    void release(@NotNull Player player) {
        Pull pull = pulls.get(player.getUniqueId());
        if (pull != null && pull.swing && pull.ticks > 2) {
            cancel(player.getUniqueId());
            player.setVelocity(pull.velocity.clone().multiply(1.1).add(new Vector(0, 0.3, 0)));
            player.getWorld().playSound(player.getLocation(), Sound.ITEM_TRIDENT_RIPTIDE_1, SoundCategory.PLAYERS, 0.4f, 1.5f);
        }
    }

    void cancel(@NotNull UUID player) {
        Pull pull = pulls.remove(player);
        if (pull != null && pull.rope != null) pull.rope.remove();
    }

    void landed(@NotNull UUID player) {
        if (!pulls.containsKey(player)) {
            used.remove(player);
        }
    }

    void forget(@NotNull UUID player) {
        cancel(player);
        used.remove(player);
    }

    /** Called every tick for players on the rope. */
    void tick(@NotNull Player player) {
        Pull pull = pulls.get(player.getUniqueId());
        if (pull == null) {
            return;
        }
        Location at = player.getLocation();
        if (at.getWorld() != pull.anchor.getWorld() || pull.ticks++ > MAX_TICKS) {
            cancel(player.getUniqueId());
            return;
        }
        if (pull.ticks <= 2) {
            // The server does not know how fast a jumping or gliding player really is, so measure it.
            Vector moved = at.toVector().subtract(pull.last);
            if (moved.lengthSquared() > pull.velocity.lengthSquared() && moved.lengthSquared() < 4) {
                pull.velocity = moved;
            }
            pull.last = at.toVector();
        }
        Vector rope = pull.anchor.toVector().subtract(at.toVector().add(new Vector(0, 1, 0)));
        double distance = rope.length();
        player.setFallDistance(0);
        if (distance < ARRIVED) {
            cancel(player.getUniqueId());
            player.setVelocity(pull.swing ? pull.velocity.clone().multiply(0.8).setY(Math.max(0.55, pull.velocity.getY() * 0.7))
                    : at.getDirection().setY(0).multiply(0.2).setY(0.5));
            return;
        }
        if (distance > pull.nearest - 0.02) {
            if (++pull.stalled > STALL_TICKS) {
                cancel(player.getUniqueId());
                return;
            }
        } else {
            pull.stalled = 0;
            pull.nearest = distance;
        }
        pull.velocity = pullVelocity(pull.velocity, rope.multiply(1 / distance), pull.swing, pull.ticks);
        player.setVelocity(pull.velocity);
        drawRope(player, pull, at.add(0, 1.1, 0));
    }

    /** Without Swing the rope goes straight to the anchor. With it, the speed you bring bends the path into an arc. */
    static @NotNull Vector pullVelocity(@NotNull Vector velocity, @NotNull Vector direction, boolean swing, int ticks) {
        return swing ? velocity.clone().multiply(0.86).add(direction.clone().multiply(0.2))
                : direction.clone().multiply(Math.min(1.1, 0.4 + ticks * 0.08));
    }

    private static void drawRope(Player player, Pull pull, Location from) {
        if (pull.rope == null) pull.rope = SkillModel.beam(SkillLook.painted(player), from, pull.anchor.toVector(), "vanguard", "beam", ROPE_WIDTH);
        else SkillModel.stretch(pull.rope, from.toVector(), pull.anchor.toVector(), ROPE_WIDTH);
        PlainParticles.show(player, from, viewer -> {
            Vector path = pull.anchor.toVector().subtract(from.toVector());
            int points = Math.max(2, (int) (path.length() * 1.5));
            for (int i = 1; i <= points; i++) {
                viewer.spawnParticle(Particle.DUST, from.clone().add(path.clone().multiply(i / (double) points)), 1, 0, 0, 0, 0, ROPE);
            }
        });
    }

    /** Shows the player which anchor the next jump would reach. */
    void showAim(@NotNull Player player) {
        if (places.anchors().isEmpty() || !mayUse(player)) {
            return;
        }
        Location anchor = aimed(player);
        if (anchor == null) {
            return;
        }
        Vector direction = player.getEyeLocation().toVector().subtract(anchor.toVector()).normalize();
        Vector side = Math.abs(direction.getY()) > 0.95 ? new Vector(1, 0, 0)
                : direction.clone().crossProduct(new Vector(0, 1, 0)).normalize();
        Vector up = side.clone().crossProduct(direction);
        Location front = anchor.clone().add(direction.multiply(0.9));
        if (!PlainParticles.wantedBy(player)) {
            ItemDisplay mark = SkillModel.spawn(SkillLook.painted(player), front, "hierophant", "reticle", new Vector3f(2.1f), SkillVfx.projectileRotation(direction));
            SkillVfx.showOnlyTo(mark, player);
            SkillVfx.removeAfter(mark, AIM_GAP + 1);
            return;
        }
        for (int i = 0; i < 12; i++) {
            double angle = Math.PI * i / 6;
            player.spawnParticle(Particle.WAX_ON, front.clone().add(side.clone().multiply(Math.cos(angle) * 0.9))
                    .add(up.clone().multiply(Math.sin(angle) * 0.9)), 1, 0, 0, 0, 0);
        }
    }

    /** Everybody sees anchors, also without the mastery. */
    void showAnchors(@NotNull Iterable<? extends World> worlds) {
        for (World world : worlds) {
            if (world.getPlayers().isEmpty()) {
                continue;
            }
            for (TravelPlaces.Anchor anchor : places.anchors()) {
                if (anchor.world().equals(world.getName()) && world.isChunkLoaded(anchor.x() >> 4, anchor.z() >> 4)) {
                    Location center = anchor.center(world);
                    PlainParticles.show(null, center, viewer -> viewer.spawnParticle(Particle.WAX_ON, center, 3, 0.45, 0.45, 0.45, 0));
                    // Large enough to stand around the whole block.
                    SkillVfx.removeAfter(SkillModel.spawn(SkillLook.painted(null), center, "hierophant", "shell", 1.8f), ANCHOR_GAP + 1);
                }
            }
        }
    }

    private @Nullable Location aimed(Player player) {
        Location eye = player.getEyeLocation();
        Vector look = eye.getDirection();
        TravelPlaces.Anchor best = null;
        double closest = Double.MAX_VALUE;
        for (TravelPlaces.Anchor anchor : places.anchors()) {
            if (!anchor.world().equals(eye.getWorld().getName())) {
                continue;
            }
            double offset = aimOffset(anchor.center(eye.getWorld()).toVector().subtract(eye.toVector()), look);
            if (offset < closest) {
                closest = offset;
                best = anchor;
            }
        }
        if (best == null) {
            return null;
        }
        Location center = best.center(eye.getWorld());
        Vector path = center.toVector().subtract(eye.toVector());
        RayTraceResult hit = eye.getWorld().rayTraceBlocks(eye, path, path.length(), FluidCollisionMode.NEVER, true);
        return hit == null || hit.getHitBlock() == null || best.isAt(hit.getHitBlock()) ? center : null;
    }

    /** @return how far the look direction misses the target, or {@link Double#MAX_VALUE} if it is out of reach */
    static double aimOffset(@NotNull Vector toTarget, @NotNull Vector look) {
        double distance = toTarget.length();
        double along = toTarget.dot(look);
        if (distance > RANGE || distance < 3 || along <= 0) {
            return Double.MAX_VALUE;
        }
        double miss = Math.sqrt(Math.max(0, distance * distance - along * along));
        return miss <= 1 + distance * 0.06 ? miss / distance : Double.MAX_VALUE;
    }
}
