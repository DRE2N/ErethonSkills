package de.erethon.hecate.ui;

import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ItemLore;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

import java.util.Arrays;

/**
 * The painted look of the bank. The art comes from tools/bank_art.py.
 */
final class BankStyle {

    private static final TextColor NAME_COLOR = TextColor.color(0xF1ECE2);
    private static final TextColor TEXT_COLOR = TextColor.color(0xC3C9C8);
    private static final int WIDTH = 176;
    private static final int TILE_ROWS = 6;
    private static final int TILE_COLUMNS = 4;
    private static final int TITLE_X = 8;
    private static final int TITLE_INDENT = 11;
    private static final String PANEL = panel();

    private BankStyle() {
    }

    /** A window title that draws the panel over the chest. */
    static Component title(Component text) {
        return Component.text()
                .append(Component.text(PANEL + move(TITLE_INDENT), NamedTextColor.WHITE).font(Key.key("hecate", "bank")))
                .append(text.font(Key.key("hecate", "bank_title")).color(NAME_COLOR))
                .shadowColor(ShadowColor.none()).build();
    }

    static ItemStack icon(String icon, Component name, Component... lore) {
        ItemStack item = ItemStack.of(Material.PAPER);
        item.setData(DataComponentTypes.ITEM_MODEL, Key.key("hecate", "bank/" + icon));
        item.setData(DataComponentTypes.CUSTOM_NAME, plain(name, NAME_COLOR));
        item.setData(DataComponentTypes.LORE, ItemLore.lore(Arrays.stream(lore).map(line -> plain(line, TEXT_COLOR)).toList()));
        return item;
    }

    private static Component plain(Component text, TextColor color) {
        return text.colorIfAbsent(color).decorationIfAbsent(TextDecoration.ITALIC, TextDecoration.State.FALSE);
    }

    private static String move(int pixels) {
        StringBuilder glyphs = new StringBuilder();
        int base = pixels < 0 ? 0xF900 : 0xFA00;
        int distance = Math.abs(pixels);
        for (int bit = 0; bit < 8; bit++) {
            if ((distance & 1 << bit) != 0) {
                glyphs.append((char) (base + (1 << bit)));
            }
        }
        return glyphs.toString();
    }

    private static String panel() {
        StringBuilder glyphs = new StringBuilder(move(-TITLE_X));
        for (int row = 0; row < TILE_ROWS; row++) {
            for (int column = 0; column < TILE_COLUMNS; column++) {
                // Bitmap glyphs advance one pixel past their art
                glyphs.append((char) (0xE000 + row * TILE_COLUMNS + column)).append(move(-1));
            }
            glyphs.append(move(-WIDTH));
        }
        return glyphs.toString();
    }
}
