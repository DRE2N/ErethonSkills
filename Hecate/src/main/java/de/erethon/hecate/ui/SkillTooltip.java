package de.erethon.hecate.ui;

import de.erethon.hecate.classes.Traitline;
import de.erethon.spellbook.api.SpellData;
import de.erethon.spellbook.api.SpellbookSpell;
import de.erethon.spellbook.combat.Control;
import de.erethon.spellbook.spells.SpellbookBaseSpell;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * The description of a skill: discipline, cost and one or two sentences. Everything that has to be calculated or looked
 * up comes below, but only for players who asked for details.
 */
public final class SkillTooltip {

    /** The client breaks lines above 170 pixels on its own, which tears the rows of the details apart. */
    static final int WIDTH = 166;
    /** On items, where {@link SpellTooltip} turns that off. Wide enough for the longest rows of the details. */
    static final int ITEM_WIDTH = 200;
    private static final TextColor TEXT = TextColor.color(0xC8C8BF);
    private static final TextColor STRONG = TextColor.color(0xFFFFFF);
    private static final TextColor TERM = TextColor.color(0xEBCB8B);
    private static final TextColor QUIET = TextColor.color(0x8E999B);
    /** For skills without a discipline. Each discipline has its own color for its energy. */
    private static final TextColor ENERGY = TextColor.color(0x6CB8F0);
    private static final TextColor ULTIMATE = TextColor.color(0xF0C878);
    private static final TextColor CONTROL = TextColor.color(0x6EC8FF);

    /** Stars around a trigger or an underscore at the edge of a term. Values can have underscores in their names. */
    private static final Pattern MARK = Pattern.compile("\\*\\*|(?<![\\w{])_(?=\\S)|(?<=\\S)_(?![\\w}])");

    /** Pieces of one word stay on one line. */
    record Piece(@NotNull String text, @NotNull TextColor color) {
    }

    /** How the player gets to the details here. The key only works on items. */
    public enum Hint { KEY, CLICK, NONE }

    /**
     * @param players whether the numbers are for a fight against players
     * @param painted whether the player has the resource pack with the symbols
     */
    public record Look(boolean details, boolean players, boolean painted, @NotNull Hint hint) {
    }

    private final boolean german;
    private final Look look;
    private final TextColor energyColor;
    private final int width;
    private final List<Component> lines = new ArrayList<>();

    private SkillTooltip(boolean german, Look look, TextColor energyColor) {
        this.german = german;
        this.look = look;
        this.energyColor = energyColor;
        this.width = look.painted() && look.hint() == Hint.KEY ? ITEM_WIDTH : WIDTH;
    }

    /** @return the lines below the name, in the language of the player */
    public static @NotNull List<Component> lines(@NotNull Player player, @NotNull SpellbookSpell spell, @Nullable Traitline discipline, @NotNull Look look) {
        SpellData data = spell.getData();
        List<Component> values = spell.getPlaceholders(player);
        boolean german = player.locale().getLanguage().equals("de");
        SkillText text = SkillText.read(data);
        if (text == null) return oldDescription(data, values, player.locale());
        List<String> names = spell instanceof SpellbookBaseSpell base ? base.getPlaceholderNames() : List.of();
        String disciplineName = discipline == null ? "" : DisciplineText.plain(discipline.getString("displayName." + (german ? "de" : "en"), ""));
        TextColor energyColor = discipline == null || discipline.getEnergyColor() == null ? ENERGY : discipline.getEnergyColor();
        return build(data, text, new SkillValues(data, names, values, look.players(), german), ControlLine.of("spells", data.getString("class")),
                disciplineName, discipline != null && data.equals(discipline.getUltimate()), energyColor, german, look);
    }

    static List<Component> build(ConfigurationSection skill, SkillText text, SkillValues values, List<Control> controls, String discipline,
                                 boolean ultimate, TextColor energyColor, boolean german, Look look) {
        SkillTooltip tooltip = new SkillTooltip(german, look, energyColor);
        tooltip.heading(text, discipline, ultimate);
        tooltip.facts(skill, text, values);
        if (!controls.isEmpty()) {
            List<Piece> pieces = new ArrayList<>();
            words(pieces, "◆ " + controls.stream().map(control -> control.label(german)).collect(Collectors.joining(", ")), CONTROL);
            tooltip.lines.addAll(tooltip.wrap(pieces));
        }
        for (String paragraph : text.paragraphs(german)) {
            tooltip.lines.add(Component.empty());
            tooltip.wrap(tooltip.pieces(paragraph, values)).forEach(tooltip.lines::add);
        }
        if (look.details() && !text.details().isEmpty()) {
            tooltip.lines.add(Component.empty());
            text.details().forEach(detail -> tooltip.detail(skill, detail, values));
        }
        if (!text.details().isEmpty()) tooltip.hint();
        return tooltip.lines;
    }

    private void heading(SkillText text, String discipline, boolean ultimate) {
        List<String> parts = new ArrayList<>();
        if (!discipline.isBlank()) parts.add(discipline);
        if (text.kind() != null) parts.add(text.kind().get(german));
        Component heading = text(String.join(" · ", parts), QUIET);
        if (ultimate) heading = heading.append(text((parts.isEmpty() ? "" : " · ") + "Ultimate", ULTIMATE));
        if (ultimate || !parts.isEmpty()) lines.add(heading);
    }

    /** Cooldown, energy and reach next to each other. */
    private void facts(ConfigurationSection skill, SkillText text, SkillValues values) {
        List<Component> facts = new ArrayList<>();
        if (skill.getDouble("cooldown") > 0) {
            facts.add(symbol(TooltipFont.Symbol.COOLDOWN, QUIET).append(text(values.value("cooldown", null, null).text() + " s", STRONG)));
        }
        if (skill.getInt("energyCost") > 0) {
            facts.add(symbol(TooltipFont.Symbol.ENERGY, energyColor).append(text(values.value("energyCost", null, null).text(), energyColor)));
        } else if (skill.getInt("energyBuildUpFromUse") > 0) {
            facts.add(symbol(TooltipFont.Symbol.ENERGY, energyColor).append(text("+" + values.value("energyBuildUpFromUse", null, null).text(), energyColor)));
        }
        if (text.reach() != null) {
            facts.add(symbol(TooltipFont.Symbol.REACH, QUIET).append(text(values.value(text.reach(), null, null).text(), STRONG)));
        }
        if (facts.isEmpty()) return;
        Component line = Component.empty();
        for (int index = 0; index < facts.size(); index++) {
            line = (index == 0 ? line : line.append(Component.text("    "))).append(facts.get(index));
        }
        lines.add(line);
    }

    private void detail(ConfigurationSection skill, SkillText.Detail detail, SkillValues values) {
        String label = detail.label() == null ? "" : detail.label().get(german);
        if (detail.scaling() == null) {
            if (detail.value() != null) row(label, pieces(detail.value().get(german), values));
            return;
        }
        SkillText.Coefficient creatures = SkillText.coefficient(skill, "entities", detail.scaling());
        SkillText.Coefficient players = SkillText.coefficient(skill, "players", detail.scaling());
        String prefix = label.isEmpty() ? "" : label + " · ";
        if (creatures != null) row(prefix + (german ? "Kreaturen" : "Creatures"), scaling(creatures, values.value(detail.scaling(), "creatures", null)));
        if (players != null) row(prefix + (german ? "Spieler" : "Players"), scaling(players, values.value(detail.scaling(), "players", null)));
    }

    /** The amount, and which share of the stat it is. */
    private List<Piece> scaling(SkillText.Coefficient coefficient, SkillValues.Value value) {
        List<Piece> pieces = new ArrayList<>();
        pieces.add(new Piece(value.text(), value.kind().color));
        pieces.add(new Piece("  " + SkillValues.percent(coefficient.factor(), german) + "\u00a0", QUIET));
        TooltipFont.Symbol symbol = symbol(value.kind());
        if (symbol != null) pieces.add(new Piece(look.painted() ? String.valueOf(symbol.glyph) : symbol.plain, QUIET));
        return pieces;
    }

    /** The label starts on the left edge and the value ends on the right one. */
    private void row(String label, List<Piece> value) {
        if (!look.painted()) {
            Component line = text(label + ": ", QUIET);
            for (Piece piece : value) line = line.append(text(piece.text(), piece.color()));
            lines.add(line);
            return;
        }
        double valueWidth = value.stream().mapToDouble(piece -> TooltipFont.width(piece.text())).sum();
        double labelWidth = TooltipFont.width(label);
        Component line = text(label, QUIET);
        if (labelWidth + valueWidth + 6 > width) {
            lines.add(line);
            if (valueWidth > width) {
                lines.addAll(wrap(value));
                return;
            }
            line = Component.empty();
            labelWidth = 0;
        }
        line = line.append(TooltipFont.space((int) Math.max(0, Math.round(width - labelWidth - valueWidth))));
        for (Piece piece : value) line = line.append(text(piece.text(), piece.color()));
        lines.add(line);
    }

    private void hint() {
        if (look.hint() == Hint.NONE) return;
        Component key = look.hint() == Hint.KEY ? Component.keybind("key.swapOffhand") : Component.text(german ? "Klick" : "Click");
        String action = look.details() ? german ? "Weniger" : "Less" : "Details";
        lines.add(Component.empty());
        lines.add(Component.text("[", QUIET).append(key).append(Component.text("] " + action)));
    }

    /** Splits a paragraph into colored pieces. Spaces are pieces of their own. */
    private List<Piece> pieces(String paragraph, SkillValues values) {
        List<Piece> pieces = new ArrayList<>();
        boolean strong = false;
        boolean term = false;
        Matcher marks = MARK.matcher(paragraph);
        int start = 0;
        boolean more = true;
        while (more) {
            more = marks.find();
            String part = paragraph.substring(start, more ? marks.start() : paragraph.length());
            TextColor color = term ? TERM : strong ? STRONG : TEXT;
            Matcher matcher = SkillText.VALUE.matcher(part);
            int end = 0;
            while (matcher.find()) {
                words(pieces, part.substring(end, matcher.start()), color);
                SkillValues.Value value = values.value(matcher.group(1), matcher.group(2), matcher.group(3));
                TooltipFont.Symbol symbol = symbol(value.kind());
                pieces.add(new Piece((symbol == null || matcher.group(3) != null ? "" : glyph(symbol)) + value.text(), value.kind().color));
                end = matcher.end();
            }
            words(pieces, part.substring(end), color);
            if (more) {
                start = marks.end();
                if (marks.group().equals("_")) term = !term;
                else strong = !strong;
            }
        }
        return pieces;
    }

    private static void words(List<Piece> pieces, String text, TextColor color) {
        for (String word : text.split("(?<= )|(?= )")) {
            if (!word.isEmpty()) pieces.add(new Piece(word, color));
        }
    }

    List<Component> wrap(List<Piece> pieces) {
        List<Component> wrapped = new ArrayList<>();
        List<Piece> line = new ArrayList<>();
        List<Piece> word = new ArrayList<>();
        for (int index = 0; index <= pieces.size(); index++) {
            Piece piece = index == pieces.size() ? null : pieces.get(index);
            if (piece != null && !piece.text().equals(" ")) {
                word.add(piece);
                continue;
            }
            if (!line.isEmpty() && width(line) + width(word) > width) {
                wrapped.add(join(line));
                line.clear();
            }
            line.addAll(word);
            word.clear();
            if (piece != null && !line.isEmpty()) line.add(piece);
        }
        if (!line.isEmpty()) wrapped.add(join(line));
        return wrapped;
    }

    private static double width(List<Piece> pieces) {
        return pieces.stream().mapToDouble(piece -> TooltipFont.width(piece.text())).sum();
    }

    /** Without the space at the end: if only that is too wide, the client adds an empty line. */
    private Component join(List<Piece> pieces) {
        int end = pieces.size();
        while (end > 0 && pieces.get(end - 1).text().equals(" ")) end--;
        Component line = Component.empty();
        for (Piece piece : pieces.subList(0, end)) line = line.append(text(piece.text(), piece.color()));
        return line;
    }

    private static @Nullable TooltipFont.Symbol symbol(SkillValues.Kind kind) {
        return switch (kind) {
            case PHYSICAL -> TooltipFont.Symbol.PHYSICAL;
            case MAGICAL -> TooltipFont.Symbol.MAGICAL;
            case HEALING -> TooltipFont.Symbol.HEALING;
            case PLAIN -> null;
        };
    }

    /** The painted symbols bring their own gap. */
    private String glyph(TooltipFont.Symbol symbol) {
        return look.painted() ? String.valueOf(symbol.glyph) : symbol.plain + "\u00a0";
    }

    private Component symbol(TooltipFont.Symbol symbol, TextColor color) {
        return Component.empty().append(text(glyph(symbol), color));
    }

    private Component text(String text, TextColor color) {
        return Component.text(text.replace('\u00a0', ' '), color).decoration(TextDecoration.ITALIC, false);
    }

    /** Skills whose file has no texts in the new form yet. */
    private static List<Component> oldDescription(SpellData data, List<Component> values, Locale locale) {
        List<Component> lines = new ArrayList<>();
        for (int index = 0; index < data.getDescriptionLineCount(); index++) {
            String key = "hecate.spellbook.spell.description." + data.getId() + "." + index;
            Component line = GlobalTranslator.render(Component.translatable(key, values), locale);
            if (PlainTextComponentSerializer.plainText().serialize(line).equals(key)) break;
            lines.add(line);
        }
        return lines;
    }
}
