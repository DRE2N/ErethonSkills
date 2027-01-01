package de.erethon.spellbook.spells.vfx;

import de.erethon.spellbook.Spellbook;
import de.erethon.spellbook.VisualSettings;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Display;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/** Shared bridge from named skill-VFX assets to client-rendered item displays. */
public final class SkillVfx {

    // Hecate sets this after the optional skill-VFX pack loads.
    public static final String LOADED_METADATA = "erethon_skill_vfx_loaded";

    /** One for every picture of the pack that was shown so far. */
    private static final Map<String, ItemStack> ITEMS = new ConcurrentHashMap<>();

    private SkillVfx() {
    }

    public static boolean availableTo(LivingEntity caster) {
        return caster instanceof Player player && player.hasMetadata(LOADED_METADATA);
    }

    /**
     * Marks a display as decoration, which players can turn off and which is left out first when somebody already sees
     * a lot. Nothing that shows where a skill goes or what it hits may be marked.
     */
    static ItemDisplay extra(ItemDisplay display) {
        if (display instanceof PacketDisplay packet) {
            packet.decoration = true;
            return display;
        }
        if (VisualSettings.isUnchanged()) return display;
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (!VisualSettings.of(player).extras()) {
                player.hideEntity(Spellbook.getInstance().getImplementer(), display);
            }
        }
        return display;
    }

    /** For what only one player may see, such as the mark they aim at. Call it right after the display was made. */
    public static void showOnlyTo(ItemDisplay display, Player player) {
        if (display instanceof PacketDisplay packet) {
            packet.only = player;
            return;
        }
        display.setVisibleByDefault(false);
        player.showEntity(Spellbook.getInstance().getImplementer(), display);
    }

    /** For what one player must not see, such as a model before their own eyes. Call it right after the display was made. */
    public static void hideFrom(ItemDisplay display, Player player) {
        if (display instanceof PacketDisplay packet) {
            packet.except = player;
            return;
        }
        player.hideEntity(Spellbook.getInstance().getImplementer(), display);
    }

    /**
     * For a dome around players: whoever is inside does not see it, because the client can't paint the areas on the ground
     * through it. Needs displays that are packets. Call it right after the display was made.
     */
    public static void hideWithin(ItemDisplay display, double radius) {
        if (display instanceof PacketDisplay packet) packet.hiddenWithin = radius;
    }

    /** For something that nobody takes away themselves. */
    public static void removeAfter(ItemDisplay display, int ticks) {
        SkillDisplays.later(ticks, display::remove);
    }

    public static ItemStack item(String effectId) {
        return ITEMS.computeIfAbsent(effectId, id -> {
            NamespacedKey key = Objects.requireNonNull(NamespacedKey.fromString("erethon:vfx/" + id),
                    "Invalid VFX effect id: " + id);
            ItemStack item = new ItemStack(Material.PAPER);
            item.setData(DataComponentTypes.ITEM_MODEL, key);
            return item;
        }).clone();
    }

    /** A flat effect that remains readable from any first-person view angle. */
    public static ItemDisplay billboard(SkillLook look, Location location, String effectId, float scale) {
        return plane(look, location, effectId, scale, Display.Billboard.CENTER, new Quaternionf());
    }

    /** Orients the painted texture's right-facing tip (+X) along travel in world space. */
    public static ItemDisplay projectile(SkillLook look, Location location, Vector direction, String effectId, float scale) {
        return plane(look, location, effectId, scale, Display.Billboard.FIXED, upright(direction, 0).mul(artRotation(effectId)));
    }

    /**
     * Moves an effect without turning it. A display adds the rotation of its location to its own, so the view direction
     * of a creature must not come along.
     */
    public static void move(Display display, Location location) {
        if (display.getX() == location.getX() && display.getY() == location.getY() && display.getZ() == location.getZ()
                && display.getYaw() == 0 && display.getPitch() == 0 && display.getWorld() == location.getWorld()) {
            return; // Many effects stay where they are and only change their size
        }
        Location target = location.clone();
        target.setRotation(0, 0);
        display.teleport(target);
    }

    /** Update a projectile whose travel vector changes, such as a returning blade. */
    public static void orientProjectile(ItemDisplay display, Vector direction) {
        if (display == null || !display.isValid()) return;
        orient(display, upright(direction, 0).mul(artRotation(display)));
    }

    /** Turns a display around its middle and leaves its size alone. */
    public static void orient(ItemDisplay display, Quaternionf rotation) {
        Transformation current = display.getTransformation();
        display.setTransformation(new Transformation(current.getTranslation(), rotation,
                current.getScale(), current.getRightRotation()));
    }

    public static Quaternionf projectileRotation(Vector direction) {
        if (direction.lengthSquared() < 0.000001) return new Quaternionf();
        Vector unit = direction.clone().normalize();
        double horizontal = Math.hypot(unit.getX(), unit.getZ());
        return new Quaternionf()
                .rotateY((float) -Math.atan2(unit.getZ(), unit.getX()))
                .rotateZ((float) Math.atan2(unit.getY(), horizontal));
    }

    /** A plane that stands along the direction. Seen from the side, but nothing more than a line for whoever fires it. */
    public static Quaternionf upright(Vector direction, float roll) {
        return projectileRotation(direction).rotateX((float) Math.toRadians(roll));
    }

    /** A plane that lies along the direction with its far end raised, so that the one behind it sees its face. */
    public static Quaternionf lying(Vector direction, float roll) {
        return projectileRotation(direction).rotateZ((float) Math.toRadians(20)).rotateX((float) Math.toRadians(-90 + roll));
    }

    /** Blades are painted from the lower left to the upper right corner. This lays them along +X like all other art. */
    public static Quaternionf artRotation(String effectId) {
        return SkillSignatureVfx.isBlade(effectId) ? new Quaternionf().rotateZ((float) Math.toRadians(-45)) : new Quaternionf();
    }

    private static Quaternionf artRotation(ItemDisplay display) {
        Key model = display.getItemStack().getData(DataComponentTypes.ITEM_MODEL);
        return artRotation(model == null ? "" : model.value().substring(model.value().lastIndexOf('/') + 1));
    }

    /** A flat effect with a caller-chosen orientation and billboard behavior. */
    public static ItemDisplay plane(SkillLook look, Location location, String effectId, float scale,
                                    Display.Billboard billboard, Quaternionf rotation) {
        return plane(look, location, effectId, new Vector3f(scale), billboard, rotation);
    }

    public static ItemDisplay plane(SkillLook look, Location location, String effectId, Vector3f size,
                                    Display.Billboard billboard, Quaternionf rotation) {
        Location spawn = location.clone();
        spawn.setYaw(0);
        spawn.setPitch(0);
        return SkillDisplays.spawn(look, spawn, display -> {
            display.setItemStack(item(effectId));
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED);
            display.setPersistent(false);
            display.setBrightness(new Display.Brightness(15, 15));
            display.setBillboard(billboard);
            display.setViewRange(1.5f);
            display.setTeleportDuration(2);
            display.setInterpolationDuration(2);
            display.setInterpolationDelay(0);
            display.setTransformation(new Transformation(new Vector3f(), new Quaternionf(rotation),
                    new Vector3f(size), new Quaternionf()));
        });
    }
}
