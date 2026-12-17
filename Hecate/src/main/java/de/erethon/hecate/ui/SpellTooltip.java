package de.erethon.hecate.ui;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Spell items for players with the Erethon pack get the painted spell tooltip: a dark plate with a
 * gold frame, the name in the cast-name face and the description in the menus' Alegreya Sans.
 */
public final class SpellTooltip {
    private static final Key STYLE = Key.key("hecate:spell");
    private static final Key TITLE_FONT = Key.key("hecate:cast_name");
    private static final Key BODY_FONT = Key.key("hecate:tooltip");

    private SpellTooltip() { }

    public static void name(Player player, ItemStack item, Component name) {
        if (!CombatHud.painted(player)) {
            item.setData(DataComponentTypes.CUSTOM_NAME, name);
            return;
        }
        item.setData(DataComponentTypes.TOOLTIP_STYLE, STYLE);
        // Style the outer component too: the client applies the item-name italics to it, and a
        // translated name only keeps the style of the component that wraps it.
        item.setData(DataComponentTypes.CUSTOM_NAME, Component.empty().font(TITLE_FONT)
                .decoration(TextDecoration.ITALIC, false).color(name.color()).append(name));
    }

    public static void lore(Player player, ItemStack item, List<Component> lines) {
        if (!CombatHud.painted(player)) {
            item.setData(DataComponentTypes.LORE, ItemLore.lore(lines));
            return;
        }
        item.setData(DataComponentTypes.TOOLTIP_STYLE, STYLE);
        List<Component> painted = new ArrayList<>(lines.size());
        for (Component line : lines) {
            painted.add(Component.empty().font(BODY_FONT).append(line));
        }
        item.setData(DataComponentTypes.LORE, ItemLore.lore(painted));
    }
}
