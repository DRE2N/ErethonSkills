package de.erethon.spellbook.spells.vfx;

import de.erethon.spellbook.Spellbook;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitRunnable;
import org.jetbrains.annotations.NotNull;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.function.BooleanSupplier;

/** A flat picture that turns to whoever looks at it, such as a mark above a creature. */
public final class FlatSign {

    private static final int GROW_TICKS = 3;
    private static final float BEAT = 1.4f;

    private final ItemDisplay display;
    private final String theme;
    private final float size;
    private final Quaternionf turn = new Quaternionf();
    private LivingEntity bearer;
    private double height;

    private FlatSign(SkillLook look, Location place, String theme, String shape, float size) {
        this.theme = theme;
        this.size = size;
        display = SkillModel.spawn(look, place, theme, shape, 0.05f);
        display.setBillboard(Display.Billboard.CENTER);
        SkillDisplays.later(1, () -> SkillModel.pose(display, new Vector3f(), new Vector3f(size), turn, GROW_TICKS));
    }

    public static @NotNull FlatSign at(@NotNull SkillLook look, @NotNull Location place, @NotNull String theme, @NotNull String shape, float size) {
        return new FlatSign(look, place, theme, shape, size);
    }

    /** @param height blocks between the head and the middle of the picture. {@link #follow} keeps it there. */
    public static @NotNull FlatSign over(@NotNull SkillLook look, @NotNull LivingEntity bearer, @NotNull String theme, @NotNull String shape,
                                         float size, double height) {
        FlatSign sign = new FlatSign(look, above(bearer, height), theme, shape, size);
        sign.bearer = bearer;
        sign.height = height;
        return sign;
    }

    /** One that follows on its own, for so many ticks and as long as the condition holds. */
    public static @NotNull FlatSign carry(@NotNull SkillLook look, @NotNull LivingEntity bearer, @NotNull String theme, @NotNull String shape,
                                          float size, double height, int ticks, @NotNull BooleanSupplier holds) {
        FlatSign sign = over(look, bearer, theme, shape, size, height);
        new BukkitRunnable() {
            private int age;

            @Override
            public void run() {
                if (++age <= ticks && holds.getAsBoolean() && sign.follow()) return;
                sign.end();
                cancel();
            }
        }.runTaskTimer(Spellbook.getInstance().getImplementer(), 1, 1);
        return sign;
    }

    /** Light that flares up in one place, turned to the viewer, and is gone again. */
    public static void flare(@NotNull SkillLook look, @NotNull Location place, @NotNull String theme, @NotNull String shape, float size, int ticks) {
        ItemDisplay light = SkillVfx.extra(SkillModel.spawn(look, place, theme, shape, size * 0.35f));
        light.setBillboard(Display.Billboard.CENTER);
        SkillDisplays.later(1, () -> SkillModel.pose(light, new Vector3f(), new Vector3f(size), new Quaternionf().rotateZ(0.6f), ticks));
        SkillDisplays.later(ticks + 1, light::remove);
    }

    /** Call it right after the sign was made. */
    public @NotNull FlatSign onlyTo(@NotNull Player player) {
        SkillVfx.showOnlyTo(display, player);
        return this;
    }

    /** For pictures that are painted across their way, such as the marks to aim with. Call it right after the sign was made. */
    public @NotNull FlatSign across() {
        turn.rotationY((float) Math.PI / 2);
        return this;
    }

    /** Changes the picture, with a short beat so that it is noticed. */
    public void show(@NotNull String shape) {
        if (!display.isValid()) return;
        display.setItemStack(SkillModel.item(theme, shape));
        SkillModel.pose(display, new Vector3f(), new Vector3f(size * BEAT), turn, 1);
        SkillDisplays.later(2, () -> SkillModel.pose(display, new Vector3f(), new Vector3f(size), turn, GROW_TICKS));
    }

    public void move(@NotNull Location place) {
        if (display.isValid()) SkillVfx.move(display, place);
    }

    /** @return whether the creature is still there to carry it */
    public boolean follow() {
        if (!display.isValid() || !bearer.isValid() || bearer.isDead() || bearer.getWorld() != display.getWorld()) return false;
        move(above(bearer, height));
        return true;
    }

    /** It flares up and is gone. */
    public void burst() {
        if (!display.isValid()) return;
        SkillModel.pose(display, new Vector3f(), new Vector3f(size * 2.2f, size * 0.1f, size), turn, 3);
        SkillDisplays.later(4, display::remove);
    }

    public void end() {
        if (!display.isValid()) return;
        SkillModel.pose(display, new Vector3f(), new Vector3f(0.02f), turn, GROW_TICKS);
        SkillDisplays.later(GROW_TICKS + 1, display::remove);
    }

    public void remove() {
        display.remove();
    }

    private static Location above(LivingEntity bearer, double height) {
        return bearer.getLocation().add(0, bearer.getHeight() + height, 0);
    }
}
