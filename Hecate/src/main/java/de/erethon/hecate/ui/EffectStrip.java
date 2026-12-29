package de.erethon.hecate.ui;

import de.erethon.spellbook.api.SpellEffect;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.ShadowColor;
import net.kyori.adventure.text.format.TextColor;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

final class EffectStrip {
    private static final Key FONT = Key.key("hecate:combat_effects");
    private static final int WIDTH = 224;
    private static final int ICON_ADVANCE = 14;
    // Each atlas row ends in generic plus and minus icons.
    private static final List<String> ICONS = List.of("bleeding", "blindness", "break", "burning",
            "confusion", "fear", "fury", "poison", "power", "regeneration", "resistance", "silence",
            "slow", "speed", "stability", "stun", "weakness", "judgement", "razormark");

    private static List<SpellEffect> active(Collection<SpellEffect> effects) {
        return effects.stream().filter(effect -> effect.getTicksLeft() > 0)
                .sorted(Comparator.comparing((SpellEffect effect) -> effect.data.isPositive())
                        .thenComparing(effect -> effect.data.getId())).toList();
    }

    private static String duration(SpellEffect effect) {
        long seconds = (effect.getTicksLeft() + 19L) / 20;
        if (seconds < 100) return seconds + "s";
        long minutes = (seconds + 59) / 60;
        if (minutes < 100) return minutes + "m";
        long hours = (minutes + 59) / 60;
        if (hours < 100) return hours + "h";
        long days = (hours + 23) / 24;
        return days < 100 ? days + "d" : "99+";
    }

    private static String label(SpellEffect effect) {
        String duration = duration(effect);
        return effect.getStacks() > 1 ? "x" + effect.getStacks() + " " + duration : duration;
    }

    static Component fallback(Collection<SpellEffect> effects) {
        if (effects.isEmpty()) return Component.empty();
        List<SpellEffect> visible = active(effects);
        Component result = Component.empty();
        for (SpellEffect effect : visible.stream().limit(2).toList()) {
            boolean buff = effect.data.isPositive();
            result = result.append(Component.text((buff ? " +" : " -") + effect.data.getId() + " " + label(effect),
                    TextColor.color(buff ? 0x86F5C2 : 0xFF9078)));
        }
        return visible.size() > 2 ? result.append(Component.text(" +" + (visible.size() - 2))) : result;
    }

    static Component render(Collection<SpellEffect> effects) {
        if (effects.isEmpty()) return Component.empty();
        List<SpellEffect> visible = active(effects);
        Component strip = Component.empty().font(FONT);
        int width = 0;
        for (int i = 0; i < visible.size(); i++) {
            SpellEffect effect = visible.get(i);
            String stacks = effect.getStacks() > 1 ? "x" + effect.getStacks() : "";
            String timer = duration(effect);
            // Reserve the tens column even at 9s. Keep both the icon and the unit anchored.
            int padding = Math.max(0, 3 - timer.length()) * CombatHud.NUMBER_ADVANCE;
            int separator = stacks.isEmpty() ? 0 : 3;
            int advance = ICON_ADVANCE + (stacks.length() + timer.length()) * CombatHud.NUMBER_ADVANCE
                    + separator + padding;
            int gap = i == 0 ? 0 : 5;
            if (width + gap + advance > WIDTH - (i + 1 < visible.size() ? 24 : 0)) {
                String overflow = "+" + (visible.size() - i);
                strip = strip.append(CombatHud.space(gap)).append(Component.text(overflow));
                width += gap + overflow.length() * CombatHud.NUMBER_ADVANCE;
                break;
            }
            boolean buff = effect.data.isPositive();
            String name = effect.data.getId().toLowerCase(Locale.ROOT);
            // Venom is the poison of bosses.
            int icon = ICONS.indexOf(name.equals("venom") ? "poison" : name);
            if (icon < 0) icon = ICONS.size() + (buff ? 0 : 1);
            char glyph = (char) (0xE600 + icon + (buff ? 0 : ICONS.size() + 2));
            TextColor color = TextColor.color(buff ? 0x86F5C2 : 0xFF9078);
            strip = strip.append(CombatHud.space(gap))
                    .append(Component.text(String.valueOf(glyph)).shadowColor(ShadowColor.none()))
                    .append(Component.text(stacks, color))
                    .append(CombatHud.space(separator + padding))
                    .append(Component.text(timer, color));
            width += gap + advance;
        }
        return Component.empty().append(CombatHud.space(-width / 2)).append(strip)
                .append(CombatHud.space(width / 2 - width));
    }
}
