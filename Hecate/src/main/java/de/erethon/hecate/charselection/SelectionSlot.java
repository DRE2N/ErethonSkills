package de.erethon.hecate.charselection;

import net.kyori.adventure.text.Component;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.entity.Display;
import org.bukkit.entity.Interaction;
import org.bukkit.entity.TextDisplay;
import org.bukkit.util.Transformation;
import org.jetbrains.annotations.Nullable;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/** One pedestal: who stands on it, the plate above and what a click does. */
final class SelectionSlot {

    private static final double PLATE_HEIGHT = 2.2;
    private static final double EMPTY_PLATE_HEIGHT = 1.1;
    private static final float SCALE = 0.95f;
    private static final float FOCUSED_SCALE = 1.15f;
    private static final int LINE_WIDTH = 150;
    private static final Color BACKGROUND = Color.fromARGB(110, 18, 17, 23);
    private static final Color FOCUSED_BACKGROUND = Color.fromARGB(230, 18, 17, 23);

    final Location location;
    final @Nullable BaseDisplay figure;
    /** Text of the plate, longer while the player looks at it. */
    final Function<Boolean, Component> text;
    /** What the mouse does here, shown in the action bar. */
    final Supplier<Component> controls;
    /** Runs on a click with whether the player sneaks. */
    final Consumer<Boolean> action;
    TextDisplay plate;
    Interaction hitbox;

    SelectionSlot(Location location, @Nullable BaseDisplay figure, Function<Boolean, Component> text,
                  Supplier<Component> controls, Consumer<Boolean> action) {
        this.location = location;
        this.figure = figure;
        this.text = text;
        this.controls = controls;
        this.action = action;
    }

    void spawn() {
        plate = text(location.clone().add(0, figure == null ? EMPTY_PLATE_HEIGHT : PLATE_HEIGHT, 0), SCALE);
        plate.setLineWidth(LINE_WIDTH);
        plate.setInterpolationDuration(3);
        update(false);
        Location base = upright(location);
        hitbox = base.getWorld().spawn(base, Interaction.class, entity -> {
            entity.setVisibleByDefault(false);
            entity.setPersistent(false);
            entity.setInteractionWidth(1.6f);
            entity.setInteractionHeight(2.4f);
            entity.setResponsive(true);
        });
    }

    void update(boolean focused) {
        plate.text(text.apply(focused));
        plate.setBackgroundColor(focused ? FOCUSED_BACKGROUND : BACKGROUND);
        plate.setInterpolationDelay(0);
        plate.setTransformation(scaled(focused ? FOCUSED_SCALE : SCALE));
    }

    void remove() {
        if (plate != null) plate.remove();
        if (hitbox != null) hitbox.remove();
    }

    /** Spawns text that only shows up for players it is revealed to. */
    static TextDisplay text(Location location, float scale) {
        Location base = upright(location);
        return base.getWorld().spawn(base, TextDisplay.class, display -> {
            display.setVisibleByDefault(false);
            display.setPersistent(false);
            display.setBillboard(Display.Billboard.VERTICAL);
            display.setDefaultBackground(false);
            display.setBackgroundColor(BACKGROUND);
            // A shadow hangs behind the letters and drifts away from them up close
            display.setShadowed(false);
            // Readable at night as well
            display.setBrightness(new Display.Brightness(15, 15));
            display.setTransformation(scaled(scale));
        });
    }

    private static Location upright(Location location) {
        Location base = location.clone();
        base.setYaw(0);
        base.setPitch(0);
        return base;
    }

    private static Transformation scaled(float scale) {
        return new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(scale), new AxisAngle4f());
    }
}
