package de.erethon.spellbook.utils;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class SpellbookTranslatorTest {

    private static final TextColor TEXT = TextColor.color(0xC8C8BF);
    private static final TextColor VALUE = TextColor.color(0x027DCA);

    @Test
    void valuesAndSymbolsKeepTheirColorToThemselves() {
        String line = SpellbookTranslator.containColors("<#C8C8BF>Tempo: <arg:0> s (5–8 <#DDA8F8>✨); aktiv <#FF8A70>+♦ x");
        TagResolver values = TagResolver.resolver("arg", (arguments, context) -> Tag.inserting(Component.text("7", VALUE)));
        Map<String, TextColor> colors = new HashMap<>();
        collect(MiniMessage.miniMessage().deserialize(line, values), null, colors);

        assertEquals(TEXT, colors.get("Tempo: "));
        assertEquals(VALUE, colors.get("7"));
        assertEquals(TEXT, colors.get(" s (5–8 "));
        assertEquals(TextColor.color(0xDDA8F8), colors.get("✨"));
        assertEquals(TEXT, colors.get("); aktiv "));
        assertEquals(TextColor.color(0xFF8A70), colors.get("+♦"));
        assertEquals(TEXT, colors.get(" x"));
    }

    @Test
    void closedTagsStayAsTheyAre() {
        String line = "<arg:0></arg> <#DDA8F8>✨</#DDA8F8>";
        assertEquals(line, SpellbookTranslator.containColors(line));
    }

    @Test
    void writtenNumbersLookLikeValues() {
        assertEquals("<#C8C8BF>Within <#027DCA>3</#027DCA> s: <#027DCA>+25%</#027DCA> (12–32) ×1.6, after <#027DCA>0.35</#027DCA> s",
                SpellbookTranslator.containColors("<#C8C8BF>Within 3 s: +25% (12–32) ×1.6, after 0.35 s"));
        assertEquals("<arg:12></arg> s", SpellbookTranslator.containColors("<arg:12> s"));
    }

    private static void collect(Component component, TextColor inherited, Map<String, TextColor> colors) {
        TextColor color = component.color() == null ? inherited : component.color();
        if (component instanceof TextComponent text && !text.content().isEmpty()) colors.put(text.content(), color);
        component.children().forEach(child -> collect(child, color, colors));
    }
}
