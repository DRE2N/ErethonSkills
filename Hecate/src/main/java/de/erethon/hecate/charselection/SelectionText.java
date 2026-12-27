package de.erethon.hecate.charselection;

import de.erethon.hecate.classes.HClass;
import de.erethon.hecate.classes.Traitline;
import de.erethon.hecate.ui.CombatHud;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ComponentLike;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.Locale;

/** Colors, fonts and recurring lines of the character lobby. */
public final class SelectionText {

    static final TextColor GOLD = TextColor.color(0xE4C58D);
    static final TextColor LIGHT = TextColor.color(0xF0F3EF);
    static final TextColor MUTED = TextColor.color(0xAEB6B4);
    static final TextColor DANGER = TextColor.color(0xE5705F);

    private static final Key NAME_FONT = Key.key("hecate:cast_name");
    private static final Key BODY_FONT = Key.key("hecate:tooltip");
    private static final Component SEPARATOR = Component.text("  ·  ", MUTED);

    private SelectionText() { }

    static Component tr(String key, TextColor color, ComponentLike... arguments) {
        return Component.translatable("hecate.character.lobby." + key, color, arguments);
    }

    /** The heading of a plate. Its font only has letters, so symbols belong in the lines below. */
    static Component name(Player player, Component name, TextColor color) {
        Component heading = Component.empty().color(color).append(name);
        return CombatHud.painted(player) ? heading.font(NAME_FONT) : heading;
    }

    static Component translated(Player player, Component text) {
        return GlobalTranslator.render(text, player.locale());
    }

    static Component body(Player player, Component text) {
        Component translated = translated(player, text);
        return CombatHud.painted(player) ? Component.empty().font(BODY_FONT).append(translated) : translated;
    }

    static Component join(Component first, Component second) {
        return Component.empty().append(first).append(SEPARATOR).append(second);
    }

    /** Classes without a color of their own are gold. */
    static TextColor color(HClass hClass) {
        TextColor color = hClass == null ? null : hClass.getColor();
        return color == null || color.value() == NamedTextColor.WHITE.value() ? GOLD : color;
    }

    /** What the discipline fights with, such as "Axe · Heavy armor". */
    public static Component gear(Traitline discipline) {
        String weapon = tag(discipline.getWeaponTags(), "weapon.");
        String armor = tag(discipline.getArmorTags(), "armor.");
        if (weapon == null && armor == null) return Component.empty();
        if (weapon == null) return tr("armor." + armor, LIGHT);
        if (armor == null) return tr("weapon." + weapon, LIGHT);
        return join(tr("weapon." + weapon, LIGHT), tr("armor." + armor, LIGHT));
    }

    /** The first tag of this kind without its prefix, or null. */
    static String tag(Collection<String> tags, String prefix) {
        return tags.stream().filter(tag -> tag.startsWith(prefix)).sorted().findFirst()
                .map(tag -> tag.substring(prefix.length()).toLowerCase(Locale.ROOT)).orElse(null);
    }
}
