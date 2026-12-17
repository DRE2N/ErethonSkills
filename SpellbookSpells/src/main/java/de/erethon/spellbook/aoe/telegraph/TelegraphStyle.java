package de.erethon.spellbook.aoe.telegraph;

/** Pattern and colours an area has for its caster and their allies. Enemies see the same pattern in warning red. */
public enum TelegraphStyle {

    // The order is the number the shader knows the pattern by.
    PLAIN(0xE0E4EA, 0xFFFFFF),
    ARCANE(0x7A5CFF, 0xD8CCFF),
    HOLY(0xFFC94A, 0xFFF3C8),
    NATURE(0x4FD05A, 0xE0FF9A),
    SHADOW(0x8A3CD8, 0xE070FF),
    FROST(0x66C8FF, 0xF0FBFF),
    FIRE(0xFF6A1E, 0xFFD860),
    STEEL(0xC8D2DC, 0xFFFFFF);

    private final int primary;
    private final int secondary;

    TelegraphStyle(int primary, int secondary) {
        this.primary = primary;
        this.secondary = secondary;
    }

    public int primary() {
        return primary;
    }

    public int secondary() {
        return secondary;
    }

    /** The style that fits the discipline a spell class belongs to. */
    public static TelegraphStyle of(Class<?> spell) {
        String name = spell.getName();
        if (name.contains(".sharpshooter.")) return ARCANE;
        if (name.contains(".saboteur.")) return STEEL;
        if (name.contains(".assassin.")) return SHADOW;
        if (name.contains(".hierophant.")) return FIRE;
        if (name.contains(".paladin.") || name.contains(".priest.")) return HOLY;
        if (name.contains(".ranger.")) return NATURE;
        if (name.contains(".warrior.")) return STEEL;
        return PLAIN;
    }
}
