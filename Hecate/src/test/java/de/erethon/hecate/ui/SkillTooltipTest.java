package de.erethon.hecate.ui;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SkillTooltipTest {

    /** Tooltip.MAX_WIDTH of the client. Wider lines are broken a second time, except on items. */
    private static final double CLIENT_WIDTH = 170;

    @Test
    void linesFitIntoTheClientTooltip() throws Exception {
        List<Component> lines = lines(SkillTooltip.Hint.CLICK);
        lines.forEach(line -> assertTrue(width(line) <= CLIENT_WIDTH, () -> width(line) + ": " + text(line)));
        assertEquals(SkillTooltip.WIDTH, width(row(lines, "Duration")), 1);
    }

    @Test
    void longRowsStayOnOneLineOnItems() throws Exception {
        List<Component> lines = lines(SkillTooltip.Hint.KEY);
        lines.forEach(line -> assertTrue(width(line) <= SkillTooltip.ITEM_WIDTH + 1, () -> width(line) + ": " + text(line)));
        Component row = row(lines, "Damage next to the target");
        assertTrue(text(row).endsWith("45% of the hit"));
        assertEquals(SkillTooltip.ITEM_WIDTH, width(row), 1);
    }

    @Test
    void advancedTextIsOnlyShownOnDemand() throws Exception {
        assertTrue(lines(SkillTooltip.Hint.KEY, true).stream().anyMatch(line -> text(line).contains("heartbeat")));
        List<Component> lines = lines(SkillTooltip.Hint.KEY, false);
        assertTrue(lines.stream().noneMatch(line -> text(line).contains("heartbeat")));
        assertTrue(text(lines.getLast()).contains("Details"));
    }

    @Test
    void finishedTextsAreWrappedAndKeepTheirColors() {
        TextColor blue = TextColor.color(0x027DCA);
        Component text = Component.text("Hold right click to raise your shield. It stops ").append(Component.text("60%", blue))
                .append(Component.text(" of damage from the front, but less if many hits come in a row."));
        List<Component> lines = SkillTooltip.wrapTexts(List.of(text, text), java.util.Locale.US, true);
        assertEquals(5, lines.size());
        assertEquals(SkillTooltip.WEAPON_WIDTH, width(SkillTooltip.attackHeading(java.util.Locale.GERMANY, true)), 1);
        lines.forEach(line -> assertTrue(width(line) <= SkillTooltip.WEAPON_WIDTH, () -> width(line) + ": " + text(line)));
        assertTrue(lines.stream().flatMap(line -> line.children().stream()).anyMatch(part -> blue.equals(part.color()) && text(part).equals("60%")));
    }

    private static Component row(List<Component> lines, String label) {
        return lines.stream().filter(line -> text(line).startsWith(label)).findFirst().orElseThrow();
    }

    private static List<Component> lines(SkillTooltip.Hint hint) throws Exception {
        return lines(hint, true);
    }

    private static List<Component> lines(SkillTooltip.Hint hint, boolean details) throws Exception {
        YamlConfiguration skill = new YamlConfiguration();
        skill.loadFromString("""
                energyCost: 35
                duration: 8
                heal: 199
                tooltip:
                  text:
                    en:
                    - Enter a _blood craze_, healing for {heal} and gaining movement speed for {duration} s.
                    - For {duration} s, your sword hits heal you for {heal} and also strike enemies next to your target.
                  advanced:
                    en:
                    - Each hit is a _heartbeat_.
                  details:
                  - label: Duration
                    value: '{duration} s'
                  - label: Damage next to the target
                    value: 45% of the hit
                  - label: Very long value
                    value: This value is far too long for one line and has to continue on the next one
                """);
        List<Component> lines = SkillTooltip.build(skill, SkillText.read(skill), new SkillValues(skill, List.of(), List.of(), false, false), List.of(),
                "Cutthroat", false, TextColor.color(0xFFFFFF), false, new SkillTooltip.Look(details, false, true, hint));
        for (Component line : lines) {
            assertFalse(text(line).endsWith(" "), () -> text(line));
        }
        return lines;
    }

    private static String text(Component line) {
        StringBuilder text = new StringBuilder(line instanceof TextComponent own ? own.content() : "");
        line.children().forEach(child -> text.append(text(child)));
        return text.toString();
    }

    private static double width(Component line) {
        double width = 0;
        for (char letter : text(line).toCharArray()) {
            width += letter >= 0xE280 && letter < 0xE288 ? 1 << letter - 0xE280 : TooltipFont.width(String.valueOf(letter));
        }
        return width;
    }
}
