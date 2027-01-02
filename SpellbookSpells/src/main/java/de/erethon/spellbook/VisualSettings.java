package de.erethon.spellbook;

import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * How a player wants to see skills. Never changes what a skill does, and dangerous areas are always shown.
 *
 * @param extras      whether sparks, rings and other decoration are shown besides the skill itself
 * @param painted     whether areas are painted by the shader instead of outlined with particles
 * @param alliedAreas whether areas of allies are shown
 * @param warning     the colour of dangerous areas
 * @param nudge       whether the view gives way a little on the own heaviest hits
 */
public record VisualSettings(boolean extras, boolean painted, boolean alliedAreas, @NotNull WarningColor warning, boolean nudge) {

    public enum WarningColor {
        RED(0xFF2A1C, 0xFF7A4A),
        YELLOW(0xFFD21C, 0xFFEE8A),
        BLUE(0x2A7BFF, 0x7AB8FF),
        PINK(0xFF2AD4, 0xFF8AEB);

        private final int primary;
        private final int secondary;

        WarningColor(int primary, int secondary) {
            this.primary = primary;
            this.secondary = secondary;
        }

        public int primary() {
            return primary;
        }

        public int secondary() {
            return secondary;
        }
    }

    public static final VisualSettings DEFAULT = new VisualSettings(true, true, true, WarningColor.RED, true);

    /** Only players who changed something. */
    private static final Map<UUID, VisualSettings> CHANGED = new ConcurrentHashMap<>();

    public static @NotNull VisualSettings of(@NotNull Player player) {
        return CHANGED.getOrDefault(player.getUniqueId(), DEFAULT);
    }

    /** Lasts until the player leaves. */
    public static void set(@NotNull Player player, @NotNull VisualSettings settings) {
        if (settings.equals(DEFAULT)) {
            CHANGED.remove(player.getUniqueId());
        } else {
            CHANGED.put(player.getUniqueId(), settings);
        }
    }

    public static void forget(@NotNull UUID player) {
        CHANGED.remove(player);
    }

    /** Whether everyone sees everything, so that nobody has to be looked up. */
    public static boolean isUnchanged() {
        return CHANGED.isEmpty();
    }
}
