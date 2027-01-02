package de.erethon.hecate.ui;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** The letters of the painted skill tooltip. The widths and symbols come from tools/tooltip_art.py. */
final class TooltipFont {

    /** Symbols of the font, with a replacement for players without the resource pack. */
    enum Symbol {
        PHYSICAL('\ue300', "⚔"), MAGICAL('\ue301', "✦"), HEALING('\ue302', "✚"), COOLDOWN('\ue303', "⌚"), ENERGY('\ue304', "⚡"), REACH('\ue305', "↔"),
        LEFT_CLICK('\ue306', ""), RIGHT_CLICK('\ue307', "");

        final char glyph;
        final String plain;

        Symbol(char glyph, String plain) {
            this.glyph = glyph;
            this.plain = plain;
        }
    }

    private static final Key SPACE = Key.key("hecate", "combat_space");
    private static final Map<Character, Double> WIDTHS = new HashMap<>();
    private static final double UNKNOWN_WIDTH = 6;

    static {
        try (InputStream input = TooltipFont.class.getResourceAsStream("/skill-tooltip-widths.json")) {
            if (input == null) throw new IOException("Missing bundled skill-tooltip-widths.json");
            JsonObject letters = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
            letters.entrySet().forEach(entry -> WIDTHS.put(entry.getKey().charAt(0), entry.getValue().getAsDouble()));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    private TooltipFont() { }

    static double width(String text) {
        double width = 0;
        for (int index = 0; index < text.length(); index++) {
            width += WIDTHS.getOrDefault(text.charAt(index), UNKNOWN_WIDTH);
        }
        return width;
    }

    static Component space(int pixels) {
        StringBuilder glyphs = new StringBuilder();
        for (; pixels > 255; pixels -= 128) glyphs.append('\uE287');
        for (int bit = 0; bit < 8; bit++) {
            if ((pixels & 1 << bit) != 0) glyphs.append((char) (0xE280 + bit));
        }
        return Component.text(glyphs.toString()).font(SPACE);
    }
}
