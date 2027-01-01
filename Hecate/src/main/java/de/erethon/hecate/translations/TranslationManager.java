package de.erethon.hecate.translations;

import de.erethon.bedrock.config.MessageHandler;
import de.erethon.hecate.Hecate;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.translation.GlobalTranslator;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public class TranslationManager {

    private final Hecate plugin;
    private MessageHandler messageHandler;

    public TranslationManager(Hecate plugin) {
        this.plugin = plugin;
        reloadTranslations();
    }

    public void reloadTranslations() {
        File languagesDir = new File(plugin.getDataFolder(), "languages");
        if (!languagesDir.exists()) {
            boolean created = languagesDir.mkdirs();
            if (!created) {
                Hecate.log("Failed to create languages directory");
                return;
            }
        }

        // Save default language files if they don't exist
        plugin.saveResource("languages/english.yml", false);
        plugin.saveResource("languages/german.yml", false);

        addNewTexts(languagesDir, "english.yml");
        addNewTexts(languagesDir, "german.yml");

        this.messageHandler = new MessageHandler(languagesDir, "hecate");
        this.messageHandler.setDefaultLanguage("english");
    }

    /** Texts that came with an update are missing in the files of a server. Existing ones may be edited, so they stay. */
    private void addNewTexts(File languagesDir, String name) {
        InputStream bundled = plugin.getResource("languages/" + name);
        if (bundled == null) return;
        File file = new File(languagesDir, name);
        YamlConfiguration texts = new YamlConfiguration();
        try (Reader reader = new InputStreamReader(bundled, StandardCharsets.UTF_8)) {
            YamlConfiguration defaults = YamlConfiguration.loadConfiguration(reader);
            texts.load(file);
            boolean changed = false;
            for (String key : defaults.getKeys(true)) {
                if (defaults.isConfigurationSection(key) || texts.contains(key)) continue;
                texts.set(key, defaults.get(key));
                changed = true;
            }
            if (changed) texts.save(file);
        } catch (IOException | InvalidConfigurationException e) {
            Hecate.log("Could not add new texts to " + file + ": " + e.getMessage());
        }
    }

    public MessageHandler getMessageHandler() {
        return messageHandler;
    }

    /** A text in English and below it in German, for kicks during login: the language of the player is not known yet. */
    public static Component inBothLanguages(String key) {
        Component text = Component.translatable(key);
        return Component.textOfChildren(GlobalTranslator.render(text, Locale.US), Component.newline(), Component.newline(),
                GlobalTranslator.render(text, Locale.GERMANY));
    }
}
