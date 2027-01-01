package de.erethon.spellbook.spells.vfx;

import org.bukkit.Color;
import org.bukkit.DyeColor;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.Particle;
import org.bukkit.entity.LivingEntity;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** What those with the resource pack see in place of a particle that was chosen in a file. */
public final class PaintedParticles {

    private static final Vector UP = new Vector(0, 1, 0);

    private PaintedParticles() {
    }

    /**
     * @param color of dust, or null for everything else
     * @param count how many particles it would be
     * @param wide  how far they are usually from the middle
     */
    public static void show(@Nullable LivingEntity source, @NotNull Location at, @NotNull Particle particle, @Nullable Color color, int count, double wide) {
        switch (particle) {
            case DUST -> grains(source, at, color == null ? Color.WHITE : color, count, wide);
            case HAPPY_VILLAGER, SPORE_BLOSSOM_AIR, ITEM_SLIME -> grains(source, at, Color.LIME, count, wide);
            case CHERRY_LEAVES -> grains(source, at, DyeColor.PINK.getColor(), count, wide);
            // They rise by themselves. What only smokes is left out.
            case FLAME, SMALL_FLAME, LAVA -> rise(source, at, "bladeweaver", "flame", count, wide);
            case SOUL_FIRE_FLAME, SOUL -> rise(source, at, "guardian", "shard", count, wide);
            case WITCH, SQUID_INK -> rise(source, at, "shadow", "shard", count, wide);
            case WAX_ON, GLOW, NOTE, ENCHANT -> rise(source, at, "hierophant", "shard", count, wide);
            case CLOUD, SNOWFLAKE, END_ROD, ELECTRIC_SPARK, WAX_OFF -> rise(source, at, "swordstorm", "shard", count, wide);
            default -> { }
        }
    }

    private static void rise(LivingEntity source, Location at, String theme, String shape, int count, double wide) {
        int pieces = Math.clamp(count / 5, 1, 9);
        SkillModel.scatter(SkillLook.painted(source), at, UP, theme, shape, pieces, 0.5 + wide, 0.4 + wide, 0.45f, 10);
    }

    private static void grains(LivingEntity source, Location at, Color color, int count, double wide) {
        BlockBurst.pieces(source, at, powder(color), count, wide, 0.1);
    }

    /** The block whose colour comes closest. */
    static Material powder(Color color) {
        DyeColor closest = DyeColor.WHITE;
        double least = Double.MAX_VALUE;
        for (DyeColor dye : DyeColor.values()) {
            Color other = dye.getColor();
            double red = other.getRed() - color.getRed(), green = other.getGreen() - color.getGreen(), blue = other.getBlue() - color.getBlue();
            double away = red * red + green * green + blue * blue;
            if (away >= least) continue;
            least = away;
            closest = dye;
        }
        return Material.valueOf(closest.name() + "_CONCRETE_POWDER");
    }

    /** The colours of the models that fit a particle, for something that flies or connects two places. */
    public static @Nullable String theme(@NotNull Particle particle) {
        return switch (particle) {
            case FLAME, SMALL_FLAME, LAVA -> "bladeweaver";
            case SOUL_FIRE_FLAME, SOUL -> "guardian";
            case WITCH, SQUID_INK -> "shadow";
            case WAX_ON, GLOW, NOTE, ENCHANT -> "hierophant";
            case CLOUD, SNOWFLAKE, END_ROD, ELECTRIC_SPARK, WAX_OFF -> "swordstorm";
            default -> null;
        };
    }
}
