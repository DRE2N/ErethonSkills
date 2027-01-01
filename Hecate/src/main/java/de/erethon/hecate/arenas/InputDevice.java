package de.erethon.hecate.arenas;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

import java.util.UUID;

/** What somebody plays with. The names are stored with every match. */
public enum InputDevice {

    JAVA, BEDROCK_TOUCH, BEDROCK_CONTROLLER, BEDROCK_KEYBOARD, UNKNOWN;

    /** Floodgate only knows what they used when they joined. */
    public static @NotNull InputDevice of(@NotNull Player player) {
        Plugin floodgate = Bukkit.getPluginManager().getPlugin("floodgate");
        // Floodgate gives them such an ID unless they have linked a Java account.
        boolean bedrock = player.getUniqueId().getMostSignificantBits() == 0;
        if (floodgate == null || !floodgate.isEnabled()) return bedrock ? UNKNOWN : JAVA;
        try {
            ClassLoader loader = floodgate.getClass().getClassLoader();
            Class<?> api = Class.forName("org.geysermc.floodgate.api.FloodgateApi", true, loader);
            Object known = api.getMethod("getPlayer", UUID.class).invoke(api.getMethod("getInstance").invoke(null), player.getUniqueId());
            if (known == null) return bedrock ? UNKNOWN : JAVA;
            Object mode = Class.forName("org.geysermc.floodgate.api.player.FloodgatePlayer", true, loader).getMethod("getInputMode").invoke(known);
            return ofMode(String.valueOf(mode));
        } catch (ReflectiveOperationException | LinkageError e) {
            return UNKNOWN;
        }
    }

    private static InputDevice ofMode(String mode) {
        return switch (mode) {
            case "TOUCH" -> BEDROCK_TOUCH;
            case "CONTROLLER" -> BEDROCK_CONTROLLER;
            case "KEYBOARD_MOUSE" -> BEDROCK_KEYBOARD;
            default -> UNKNOWN;
        };
    }
}
