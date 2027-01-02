package de.erethon.spellbook.aoe.telegraph;

/** Pattern and colours an area has for its caster and their allies. Enemies see the same pattern in their warning colour. */
public enum TelegraphStyle {

    // The order is the number the shader knows the pattern by.
    PLAIN(0xE0E4EA, 0xFFFFFF),
    ARCANE(0x7A5CFF, 0xD8CCFF),
    HOLY(0xFFC94A, 0xFFF3C8),
    NATURE(0x4FD05A, 0xE0FF9A),
    SHADOW(0x8A3CD8, 0xE070FF),
    FROST(0x66C8FF, 0xF0FBFF),
    FIRE(0xFF6A1E, 0xFFD860),
    STEEL(0xC8D2DC, 0xFFFFFF),
    /** Runs down like blood, but not in red: that is how enemies warn, and a Cutthroat would not know whose it is. */
    BLOOD(0xC21A80, 0xFF8ACC),
    SCOPE(0x35D6E6, 0xE4FFFF),
    BULWARK(0x4A94FF, 0xDDEEFF),
    PYRE(0xF0A020, 0xFFF0B4),
    BRAND(0xF4DCC0, 0xD8261C),
    STORM(0x86E8CC, 0xF4FFFC),
    WEAVE(0xE06A08, 0xFFDC96),
    QUAKE(0x96694A, 0xFF7A28),
    /**
     * Black ground with skulls, a single one if the area is small: this kills. It looks the same for everybody, whatever
     * their warning colour, so it has to stay rare. Only for circles.
     */
    DOOM(0x9A2CFF, 0xF6EEDC);

    private final int primary;
    private final int secondary;

    TelegraphStyle(int primary, int secondary) {
        this.primary = primary;
        this.secondary = secondary;
    }

    /** Enemies see its own colours instead of their warning colour. */
    boolean isUnmistakable() {
        return this == DOOM;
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
        if (name.contains(".cutthroat.")) return BLOOD;
        if (name.contains(".sharpshooter.")) return SCOPE;
        if (name.contains(".saboteur.")) return STEEL;
        if (name.contains(".assassin.")) return SHADOW;
        if (name.contains(".guardian.")) return BULWARK;
        if (name.contains(".hierophant.")) return PYRE;
        if (name.contains(".inquisitor.")) return BRAND;
        if (name.contains(".paladin.") || name.contains(".priest.")) return HOLY;
        if (name.contains(".ranger.")) return NATURE;
        if (name.contains(".swordstorm.")) return STORM;
        if (name.contains(".bladeweaver.")) return WEAVE;
        if (name.contains(".vanguard.")) return QUAKE;
        if (name.contains(".warrior.")) return STEEL;
        return PLAIN;
    }
}
