package de.erethon.spellbook.spells.vfx;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.concurrent.ThreadLocalRandom;

/** Crumbs of a block that are thrown up and fall down again. Those without the resource pack see them as particles. */
public final class BlockBurst {

    private static final int PARTICLES_PER_PIECE = 8;
    private static final int MOST_PIECES = 14;
    private static final int RISE_TICKS = 4;
    private static final int FALL_TICKS = 7;

    private BlockBurst() {
    }

    /**
     * @param source whose effect it is, see {@link PlainParticles#show}
     * @param count  how many particles it would be
     * @param wide   how far they are usually from the middle
     */
    public static void show(@Nullable LivingEntity source, @NotNull Location at, @NotNull Material block, int count, double wide, double high) {
        show(source, at, block.createBlockData(), count, wide, high);
    }

    public static void show(@Nullable LivingEntity source, @NotNull Location at, @NotNull BlockData block, int count, double wide, double high) {
        PlainParticles.show(source, at, viewer -> viewer.spawnParticle(Particle.BLOCK, at, count, wide, high, wide, block));
        pieces(source, at, block.getMaterial(), count, wide, high);
    }

    /** Crumbs of whatever lies below that place. */
    public static void ground(@Nullable LivingEntity source, @NotNull Location at, int count, double wide) {
        show(source, at, at.clone().subtract(0, 0.5, 0).getBlock().getBlockData(), count, wide, 0.1);
    }

    /** Only for those with the resource pack. */
    public static void pieces(@Nullable LivingEntity source, @NotNull Location at, @NotNull Material block, int count, double wide, double high) {
        if (block.isAir() || !block.isItem() || count <= 0) return;
        ThreadLocalRandom random = ThreadLocalRandom.current();
        SkillLook look = SkillLook.painted(source);
        ItemStack item = new ItemStack(block);
        for (int i = Math.clamp(count / PARTICLES_PER_PIECE, 1, MOST_PIECES); i > 0; i--) {
            Location from = at.clone().add(random.nextGaussian() * wide * 0.7, random.nextGaussian() * high * 0.7, random.nextGaussian() * wide * 0.7);
            from.setRotation(0, 0);
            Vector3f size = new Vector3f(random.nextFloat(0.08f, 0.22f));
            Quaternionf turned = new Quaternionf().rotateXYZ(random.nextFloat(6), random.nextFloat(6), random.nextFloat(6));
            ItemDisplay piece = SkillVfx.extra(SkillDisplays.spawn(look, from, display -> {
                display.setItemStack(item);
                display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.NONE);
                display.setPersistent(false);
                display.setTransformation(new Transformation(new Vector3f(), turned, size, new Quaternionf()));
            }));
            Vector3f top = new Vector3f(random.nextFloat(-0.6f, 0.6f), random.nextFloat(0.3f, 1), random.nextFloat(-0.6f, 0.6f));
            Vector3f end = new Vector3f(top.x * 2, -0.2f, top.z * 2);
            SkillDisplays.later(1, () -> SkillModel.pose(piece, top, size, new Quaternionf(turned).rotateX(1.5f), RISE_TICKS));
            SkillDisplays.later(1 + RISE_TICKS, () -> SkillModel.pose(piece, end, new Vector3f(), new Quaternionf(turned).rotateX(3), FALL_TICKS));
            SkillVfx.removeAfter(piece, 2 + RISE_TICKS + FALL_TICKS);
        }
    }
}
