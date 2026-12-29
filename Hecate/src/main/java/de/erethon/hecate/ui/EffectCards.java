package de.erethon.hecate.ui;

import de.erethon.aergia.Aergia;
import de.erethon.rhea.RheaText;
import de.erethon.spellbook.api.EffectData;
import de.erethon.spellbook.api.SpellEffect;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TranslatableComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * What the spell effects on a player do, as cards below the player list. In combat mode they take the place of the state of
 * the war, or of the powers in a dungeon, for as long as there are any effects. The sheets and symbols come from tools/effect_cards.py.
 */
public final class EffectCards {

    /** One effect, with its texts in the language of the player. */
    record Card(int icon, boolean good, String name, String description, int stacks, String time) {
    }

    private static final int UPDATE_TICKS = 5;
    private static final int MOST = 8;
    private static final int COLUMNS = 2;
    private static final int COLUMN_GAP = 6;
    private static final int WIDTH = 150;
    private static final int TILES = 3;
    private static final int ICON_LEFT = 4;
    private static final int ICON_ADVANCE = 19;
    private static final int TEXT_LEFT = 27;
    private static final int TEXT_RIGHT = 144;
    private static final int TEXT_GAP = 4;
    private static final Key CARD_FONT = Key.key("hecate:effect_card");
    private static final Key TEXT_FONT = Key.key("hecate:effect_text");
    private static final char GOOD_SHEET = '\ue700';
    private static final char BAD_SHEET = '\ue703';
    private static final char FIRST_SYMBOL = '\ue710';
    private static final TextColor GOOD = TextColor.color(0x86F5C2);
    private static final TextColor BAD = TextColor.color(0xFF9078);
    private static final TextColor CREAM = TextColor.color(0xEDE6D6);
    private static final TextColor GOLD = TextColor.color(0xF2D595);
    private static final TextColor MUTED = TextColor.color(0xA9AFA6);

    private static RheaText nameWidths;
    private static RheaText textWidths;

    private final Player player;
    private Component shown;
    private int ticks;

    public EffectCards(Player player) {
        this.player = player;
    }

    /** Only sends the cards when they changed. */
    public void tick() {
        if (ticks++ % UPDATE_TICKS != 0 || !Bukkit.getPluginManager().isPluginEnabled("Aergia")) return;
        List<SpellEffect> effects = EffectStrip.active(player.getEffects());
        if (effects.isEmpty()) {
            hide();
            return;
        }
        Component cards = render(effects, player.locale(), CombatHud.painted(player));
        if (cards.equals(shown)) return;
        shown = cards;
        Aergia.inst().getEScoreboard().setPlayerListFooter(player, cards);
    }

    public void hide() {
        if (shown == null) return;
        shown = null;
        if (Bukkit.getPluginManager().isPluginEnabled("Aergia")) Aergia.inst().getEScoreboard().setPlayerListFooter(player, null);
    }

    private static Component render(List<SpellEffect> effects, Locale locale, boolean painted) {
        List<Card> cards = effects.stream().limit(MOST).map(effect -> new Card(EffectStrip.icon(effect), effect.data.isPositive(),
                text(effect.data, "name", effect.data.getId(), locale), text(effect.data, "description", "", locale),
                effect.getStacks(), EffectStrip.duration(effect))).toList();
        return render(cards, effects.size() - cards.size(), painted);
    }

    /** The file of the effect goes first. The texts of the usual effects come with the plugin. */
    private static String text(EffectData data, String field, String otherwise, Locale locale) {
        boolean german = locale.getLanguage().equals("de");
        for (String path : List.of(field + (german ? ".de" : ".en"), field + (german ? ".en" : ".de"), field)) {
            String own = data.isList(path) ? String.join(" ", data.getStringList(path)) : data.isString(path) ? data.getString(path) : "";
            if (!own.isBlank()) return MiniMessage.miniMessage().stripTags(own).strip();
        }
        Component text = GlobalTranslator.render(Component.translatable("hecate.effects." + data.getId().toLowerCase(Locale.ROOT) + "." + field), locale);
        return text instanceof TranslatableComponent ? otherwise : PlainTextComponentSerializer.plainText().serialize(text);
    }

    /** @param hidden how many effects there was no room for */
    static Component render(List<Card> cards, int hidden, boolean painted) {
        List<Component> lines = new ArrayList<>();
        lines.add(Component.empty());
        if (painted) {
            int columns = Math.min(COLUMNS, cards.size());
            for (int first = 0; first < cards.size(); first += columns) {
                Component top = Component.empty();
                Component bottom = Component.empty();
                for (int column = 0; column < columns; column++) {
                    if (column > 0) {
                        top = top.append(space(COLUMN_GAP));
                        bottom = bottom.append(space(COLUMN_GAP));
                    }
                    // Every line is centered on its own, so all have to be equally wide.
                    boolean there = first + column < cards.size();
                    top = top.append(there ? top(cards.get(first + column)) : space(WIDTH));
                    bottom = bottom.append(there ? bottom(cards.get(first + column)) : space(WIDTH));
                }
                lines.add(top);
                lines.add(bottom);
                lines.add(Component.empty());
            }
        } else {
            for (Card card : cards) {
                lines.add(Component.text(card.name() + (card.stacks() > 1 ? " x" + card.stacks() : ""), card.good() ? GOOD : BAD)
                        .append(Component.text(" " + card.time(), CREAM))
                        .append(Component.text(card.description().isEmpty() ? "" : "  " + card.description(), MUTED)));
            }
        }
        if (hidden > 0) lines.add(painted ? Component.text("+" + hidden, MUTED).font(TEXT_FONT) : Component.text("+" + hidden, MUTED));
        lines.add(Component.empty());
        // The player list does not know newline components, so each break is part of a text.
        Component footer = Component.empty().append(lines.getFirst());
        for (Component line : lines.subList(1, lines.size())) footer = footer.append(Component.text("\n")).append(line);
        return painted ? footer.shadowColor(ShadowColor.none()) : footer;
    }

    /** The sheet with the symbol, the name, the stacks and the time. The sheet reaches down behind the next two lines. */
    private static Component top(Card card) {
        prepare();
        StringBuilder sheet = new StringBuilder();
        for (int tile = 0; tile < TILES; tile++) {
            // Each tile advances one pixel past its art
            sheet.append((char) ((card.good() ? GOOD_SHEET : BAD_SHEET) + tile)).append(spaces(-1));
        }
        sheet.append(spaces(ICON_LEFT - WIDTH));
        String stacks = card.stacks() > 1 ? "×" + card.stacks() : "";
        double stacksWidth = stacks.isEmpty() ? 0 : TEXT_GAP + nameWidths.width(stacks, false);
        double time = TEXT_RIGHT - nameWidths.width(card.time(), false);
        String name = fit(nameWidths, card.name(), time - TEXT_GAP - TEXT_LEFT - stacksWidth);
        double end = TEXT_LEFT + nameWidths.width(name, false) + stacksWidth;
        return Component.empty().font(CARD_FONT)
                .append(Component.text(sheet.toString(), NamedTextColor.WHITE))
                .append(Component.text(String.valueOf((char) (FIRST_SYMBOL + card.icon())), card.good() ? GOOD : BAD))
                .append(space(TEXT_LEFT - ICON_LEFT - ICON_ADVANCE))
                .append(Component.text(name, CREAM))
                .append(stacks.isEmpty() ? Component.empty() : Component.text(spaces(TEXT_GAP) + stacks, GOLD))
                .append(Component.text(spaces(time - end) + card.time() + spaces(WIDTH - TEXT_RIGHT), card.good() ? GOOD : BAD));
    }

    private static Component bottom(Card card) {
        prepare();
        String text = fit(textWidths, card.description(), TEXT_RIGHT - TEXT_LEFT);
        return Component.text(spaces(TEXT_LEFT) + text + spaces(WIDTH - TEXT_LEFT - textWidths.width(text, false)), MUTED).font(TEXT_FONT);
    }

    private static String fit(RheaText widths, String text, double width) {
        if (widths.width(text, false) <= width) return text;
        String shorter = text;
        while (!shorter.isEmpty() && widths.width(shorter + "…", false) > width) shorter = shorter.substring(0, shorter.length() - 1).stripTrailing();
        return shorter + "…";
    }

    private static void prepare() {
        if (nameWidths != null) return;
        textWidths = new RheaText(EffectCards.class.getResourceAsStream("/rhea/discipline/AlegreyaSans-Regular.ttf"), 9.5f, 4);
        nameWidths = new RheaText(EffectCards.class.getResourceAsStream("/rhea/discipline/AlegreyaSans-Bold.ttf"), 10.5f, 4);
    }

    private static Component space(double pixels) {
        return Component.text(spaces(pixels)).font(CARD_FONT);
    }

    /** An empty space of this many pixels, to a quarter. Negative ones only move by whole pixels. */
    private static String spaces(double pixels) {
        long quarters = Math.round(Math.abs(pixels) * 4);
        char first = pixels < 0 ? '\ue610' : '\ue600';
        StringBuilder space = new StringBuilder();
        for (int bit = 8; bit >= 0; bit--) if ((quarters / 4 & 1L << bit) != 0) space.append((char) (first + bit));
        if ((quarters & 2) != 0) space.append('\ue621');
        if ((quarters & 1) != 0) space.append('\ue620');
        return space.toString();
    }
}
