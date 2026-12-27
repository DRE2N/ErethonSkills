package de.erethon.hecate.ui;

import de.erethon.papyrus.PDamageType;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;

public class DamageColor {

    public static TextColor getColorForDamageType(PDamageType type) {
        if (type == null) {
            return NamedTextColor.WHITE;
        }
        switch (type) {
            case AIR -> {
                return TextColor.color(0x00FFFF);
            }
            case EARTH -> {
                return TextColor.color(0x00FF00);
            }
            case FIRE -> {
                return TextColor.color(0xFF7B00);
            }
            case MAGIC -> {
                return TextColor.color(0xB99AF5);
            }
            case PHYSICAL -> {
                return TextColor.color(0xF58A4B);
            }
            case WATER -> {
                return TextColor.color(0x0000FF);
            }
            case PURE -> {
                return NamedTextColor.GOLD;
            }
        }
        return NamedTextColor.WHITE;
    }
}
