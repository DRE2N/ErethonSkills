package de.erethon.spellbook.spells.vfx;

import io.papermc.paper.datacomponent.DataComponentType;
import io.papermc.paper.datacomponent.DataComponentTypes;
import org.bukkit.Material;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.BiFunction;

/**
 * The weapon somebody holds, as others see it. Skills show it in their effects, so that a rare weapon or an appearance from
 * the wardrobe also counts there. Get it when the skill begins, as people can change their weapon.
 */
public final class HeldWeapon {

    /** All that changes how an item looks. The rest would only make the packets larger. */
    private static final List<DataComponentType.Valued<?>> LOOKS = List.of(DataComponentTypes.ITEM_MODEL, DataComponentTypes.CUSTOM_MODEL_DATA,
            DataComponentTypes.DYED_COLOR, DataComponentTypes.BANNER_PATTERNS, DataComponentTypes.BASE_COLOR, DataComponentTypes.TRIM);

    private static volatile BiFunction<Player, ItemStack, ItemStack> appearance = (holder, item) -> item;

    private HeldWeapon() {
    }

    /** @param appearance gives the item with the appearance its holder has chosen for it, or the same item. Null for none */
    public static void setAppearance(@Nullable BiFunction<Player, ItemStack, ItemStack> appearance) {
        HeldWeapon.appearance = appearance == null ? (holder, item) -> item : appearance;
    }

    /** @return a copy that only has the looks of the weapon, or null if they hold none */
    public static @Nullable ItemStack of(@NotNull LivingEntity holder) {
        return holder.getEquipment() == null ? null : looks(holder, holder.getEquipment().getItemInMainHand());
    }

    /** @return like {@link #of} for a shield or second weapon in the other hand */
    public static @Nullable ItemStack inOffHand(@NotNull LivingEntity holder) {
        return holder.getEquipment() == null ? null : looks(holder, holder.getEquipment().getItemInOffHand());
    }

    private static @Nullable ItemStack looks(LivingEntity holder, ItemStack item) {
        if (!isWeapon(item)) return null;
        ItemStack seen = holder instanceof Player player ? appearance.apply(player, item) : item;
        ItemStack copy = ItemStack.of(seen.getType());
        for (DataComponentType.Valued<?> look : LOOKS) copy(seen, copy, look);
        if (seen.hasData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE) || !seen.getEnchantments().isEmpty()) {
            Boolean glint = seen.getData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE);
            copy.setData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, glint == null || glint);
        }
        return copy;
    }

    private static <T> void copy(ItemStack from, ItemStack to, DataComponentType.Valued<T> look) {
        T value = from.getData(look);
        if (value != null) to.setData(look, value);
    }

    private static boolean isWeapon(ItemStack item) {
        if (item.isEmpty()) return false;
        return item.hasData(DataComponentTypes.WEAPON) || item.hasData(DataComponentTypes.BLOCKS_ATTACKS)
                || item.getType() == Material.BOW || item.getType() == Material.CROSSBOW;
    }
}
