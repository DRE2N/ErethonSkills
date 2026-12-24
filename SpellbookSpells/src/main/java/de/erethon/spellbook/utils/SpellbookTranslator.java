package de.erethon.spellbook.utils;

import de.erethon.bedrock.chat.MiniMessageTranslator;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.util.TriState;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

public class SpellbookTranslator extends MiniMessageTranslator {

    private static final Pattern VALUE = Pattern.compile("(<arg:\\d+>)(?!</arg)");
    private static final Pattern SYMBOL = Pattern.compile("<(#[0-9a-fA-F]{6})>(\\+?[✨⚔✚♦])(?!</)");

    private final Map<String, Map<Locale, String>> translations = new HashMap<>();

    public void registerTranslation(String key, String translation, Locale locale) {
        translations.computeIfAbsent(key, k -> new HashMap<>()).put(locale, containColors(translation));
    }

    /** Values and scaling symbols color only themselves. Without a closing tag the rest of the line takes their color. */
    static String containColors(String text) {
        return SYMBOL.matcher(VALUE.matcher(text).replaceAll("$1</arg>")).replaceAll("<$1>$2</$1>");
    }

    @Override
    public @NotNull Key name() {
        return Key.key("spellbook");
    }

    @Override
    public @NotNull TriState hasAnyTranslations() {
        return TriState.TRUE;
    }

    @Override
    protected @Nullable String getMiniMessageString(@NotNull String key, @NotNull Locale locale) {
        Map<Locale, String> map = translations.get(key);
        if (map == null) {
            return null;
        }
        if (map.get(locale) == null) { // fallback to US
            locale = Locale.US;
        }
        return map.get(locale);
    }
}
