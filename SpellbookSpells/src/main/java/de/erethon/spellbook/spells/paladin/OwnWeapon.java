package de.erethon.spellbook.spells.paladin;


import de.erethon.spellbook.spells.vfx.HeldWeapon;
import de.erethon.spellbook.spells.vfx.SkillLook;
import de.erethon.spellbook.spells.vfx.SkillModel;
import de.erethon.spellbook.spells.vfx.SkillVfx;
import io.papermc.paper.datacomponent.DataComponentTypes;
import net.kyori.adventure.key.Key;

import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.entity.ItemDisplay;
import org.bukkit.entity.LivingEntity;
import org.bukkit.inventory.ItemStack;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The weapon of the caster in the air, with its appearance. If they hold none, a shape of the skill pack
 * stands in for it.
 */
public final class OwnWeapon {

    /** How large both are in the hand, in blocks. */
    private static final float BLADE_LENGTH = 2.2f;
    /** Held items point up, everything of the skill pack looks along +X. */
    private static final Quaternionf BLADE_TURN = new Quaternionf().rotateZ((float) -Math.PI / 2);

    private final ItemDisplay display;
    private final boolean own;

    private OwnWeapon(SkillLook look, @Nullable ItemStack item, Location at, Vector way, String theme, float size) {
        own = item != null;
        display = SkillModel.spawn(look, at, theme, "spear", new Vector3f(size), new Quaternionf());
        if (own) {
            display.setItemStack(item);
            display.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.THIRDPERSON_RIGHTHAND);
        }
        pose(new Vector3f(), way, 0, size, 0);
    }

    /** @param length from one end to the other */
    public static @NotNull OwnWeapon blade(SkillLook look, LivingEntity caster, Location at, Vector way, String theme, float length) {
        return new OwnWeapon(look, HeldWeapon.of(caster), at, way, theme, length);
    }

    /** @return the looks of the shield somebody carries in either hand, or null */
    public static @Nullable ItemStack shieldOf(LivingEntity caster) {
        if (caster.getEquipment() == null) return null;
        if (isShield(caster.getEquipment().getItemInOffHand())) return HeldWeapon.inOffHand(caster);
        return isShield(caster.getEquipment().getItemInMainHand()) ? HeldWeapon.of(caster) : null;
    }

    /** Weapons that can only block do not count. */
    private static boolean isShield(ItemStack item) {
        if (item.getType() == Material.SHIELD) return true;
        Key model = item.isEmpty() ? null : item.getData(DataComponentTypes.ITEM_MODEL);
        return model != null && model.value().contains("shield");
    }

    public @NotNull ItemDisplay display() {
        return display;
    }

    public void move(@NotNull Location place) {
        SkillVfx.move(display, place);
    }

    /** @param roll turns it around its way, in radians */
    public void pose(Vector3f offset, Vector way, double roll, float size, int ticks) {
        Quaternionf rotation = SkillVfx.projectileRotation(way).rotateX((float) roll);
        if (!own) {
            SkillModel.pose(display, offset, new Vector3f(size), rotation, ticks);
            return;
        }
        float scale = size / BLADE_LENGTH;
        SkillModel.pose(display, offset, new Vector3f(scale), rotation.mul(BLADE_TURN), ticks);
    }

    public void remove() {
        display.remove();
    }
}
