package de.erethon.hecate.ui;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import io.papermc.paper.datacomponent.item.TooltipDisplay;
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
    /** The same plate in a wider frame, with light running along the gold. */
    private static final Key ULTIMATE_STYLE = Key.key("hecate:ultimate");
    private static final Key TITLE_FONT = Key.key("hecate:cast_name");
    private static final Key BODY_FONT = Key.key("hecate:tooltip");

    private SpellTooltip() { }

    /** The font of the lines, for places that show them without an item. */
    static Component body(Component line) {
        return Component.empty().font(BODY_FONT).append(line);
    }

    public static void name(Player player, ItemStack item, Component name, boolean ultimate) {
        if (!CombatHud.painted(player)) {
            item.setData(DataComponentTypes.CUSTOM_NAME, name);
            return;
        }
        item.setData(DataComponentTypes.TOOLTIP_STYLE, ultimate ? ULTIMATE_STYLE : STYLE);
        // Style the outer component too: the client applies the item-name italics to it, and a
        // translated name only keeps the style of the component that wraps it.
        item.setData(DataComponentTypes.CUSTOM_NAME, Component.empty().font(TITLE_FONT)
                .decoration(TextDecoration.ITALIC, false).color(name.color()).append(name));
    }

    public static void lore(Player player, ItemStack item, List<Component> lines, boolean ultimate) {
        keepLines(item);
        if (!CombatHud.painted(player)) {
            item.setData(DataComponentTypes.LORE, ItemLore.lore(lines));
            return;
        }
        item.setData(DataComponentTypes.TOOLTIP_STYLE, ultimate ? ULTIMATE_STYLE : STYLE);
        List<Component> painted = new ArrayList<>(lines.size());
        for (Component line : lines) {
            painted.add(Component.empty().font(BODY_FONT).decoration(TextDecoration.ITALIC, false).append(line));
        }
        item.setData(DataComponentTypes.LORE, ItemLore.lore(painted));
    }

    /** The lines are already wrapped. Otherwise the client breaks them again above 170 pixels. */
    private static void keepLines(ItemStack item) {
        TooltipDisplay.Builder display = TooltipDisplay.tooltipDisplay().splitLines(false);
        TooltipDisplay current = item.getData(DataComponentTypes.TOOLTIP_DISPLAY);
        if (current != null) display.hideTooltip(current.hideTooltip()).hiddenComponents(current.hiddenComponents());
        item.setData(DataComponentTypes.TOOLTIP_DISPLAY, display.build());
    }
}
