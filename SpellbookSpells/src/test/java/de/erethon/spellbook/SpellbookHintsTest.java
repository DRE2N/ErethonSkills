package de.erethon.spellbook;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Authors see a hint for every value of a skill, trait or effect file. The hints live in spellbook-hints.json; this
 * fails when a value has none.
 * <p>
 * It sees the config files kept in this repository and the keys that the classes named in the hints read from their
 * file. It does not see the files on a server, classes without hints, keys that are read through other helpers or by
 * other classes, and whether a hint is still true.
 */
class SpellbookHintsTest {

    private static final String RESOURCE = "META-INF/erethon/spellbook-hints.json";
    private static final String UNUSED = "Not used by the code.";
    private static final List<String> TYPES = List.of("spells", "traits", "effects");

    /** Disciplines that are no longer in the game. */
    private static final List<String> GONE = List.of("ranger.druid.", "warrior.duelist.");

    /** Gradle runs the tests in the folder of this module. */
    private static final Path SOURCES = Path.of("src/main/java/de/erethon/spellbook");
    private static final Path SPELL_CONFIGS = Path.of("spellconfigs");
    private static final Path RUN_CONFIGS = Path.of("../Hecate/run/plugins/Spellbook");

    private static final Pattern READ = Pattern.compile(
            "\\b(?:data|spellData|traitData|effectData)\\s*\\.\\s*get(?:Int|Double|Long|Boolean|String|StringList)\\s*\\(\\s*\"([^\"]+)\"");
    /** The helper of the discipline traits for an amount that grows with an attribute. */
    private static final Pattern POWER = Pattern.compile("\\bpower\\s*\\(\\s*\"([^\"]+)\"");
    /** A named coefficient section, the last argument of the helpers that scale a value. */
    private static final Pattern SECTION = Pattern.compile(
            "\\b(?:getScaledValue|getRangedValue|getGrowingValue|getVariedAttributeBasedDamage|hit)\\s*\\([^;]*,\\s*\"(\\w+)\"\\s*\\)");
    private static final Pattern PARENT = Pattern.compile("\\bclass\\s+\\w+\\s+extends\\s+(\\w+)");

    private final JsonObject hints = load();

    @Test
    void everyHintIsComplete() {
        Set<String> problems = new TreeSet<>();
        Set<String> kinds = hints.getAsJsonObject("kinds").keySet();
        check("common", hints.getAsJsonObject("common"), kinds, true, problems);
        for (String type : TYPES) {
            for (Map.Entry<String, JsonElement> entry : hints.getAsJsonObject(type).entrySet()) {
                check(type + " " + entry.getKey(), entry.getValue().getAsJsonObject(), kinds, false, problems);
                if (!Files.isRegularFile(source(type, entry.getKey()))) {
                    problems.add(type + " " + entry.getKey() + ": there is no such class");
                }
            }
        }
        assertNone("Hints that are incomplete", problems);
    }

    @Test
    void configsInTheRepositoryHaveHints() throws Exception {
        Set<String> problems = new TreeSet<>();
        int seen = configs(SPELL_CONFIGS, "spells", problems);
        for (String type : TYPES) {
            seen += configs(RUN_CONFIGS.resolve(type), type, problems);
        }
        assertTrue(seen > 0, "Found no config files in " + SPELL_CONFIGS.toAbsolutePath() + ". Run the test in the SpellbookSpells folder.");
        assertNone("Config keys without a hint", problems);
    }

    @Test
    void keysTheClassesReadHaveHints() throws IOException {
        Set<String> problems = new TreeSet<>();
        for (String type : TYPES) {
            for (String name : hints.getAsJsonObject(type).keySet()) {
                Path file = source(type, name);
                // The class and everything it extends: the bases read keys for it.
                while (file != null && Files.isRegularFile(file)) {
                    String code = Files.readString(file, StandardCharsets.UTF_8);
                    String where = type + " " + name + " (" + file.getFileName() + ")";
                    for (Pattern pattern : List.of(READ, POWER)) {
                        Matcher matcher = pattern.matcher(code);
                        while (matcher.find()) {
                            String key = matcher.group(1);
                            if (!key.startsWith("coefficients.")) require(type, name, key, where, problems);
                        }
                    }
                    Matcher section = SECTION.matcher(code);
                    while (section.find()) {
                        require(type, name, "coefficients." + section.group(1), where, problems);
                    }
                    file = parent(file, code);
                }
            }
        }
        assertNone("Keys that a class reads without a hint", problems);
    }

    private int configs(Path folder, String type, Set<String> problems) throws Exception {
        if (!Files.isDirectory(folder)) return 0;
        List<Path> files;
        try (Stream<Path> walk = Files.walk(folder)) {
            files = walk.filter(path -> path.getFileName().toString().endsWith(".yml")).sorted().toList();
        }
        Set<String> attributes = hints.getAsJsonObject("attributes").keySet();
        int seen = 0;
        for (Path file : files) {
            YamlConfiguration config = new YamlConfiguration();
            config.loadFromString(Files.readString(file, StandardCharsets.UTF_8));
            String name = config.getString("class");
            if (name == null) continue;
            if (!hints.getAsJsonObject(type).has(name)) {
                if (folder == SPELL_CONFIGS && GONE.stream().noneMatch(name::startsWith) && Files.isRegularFile(source(type, name))) problems.add(type + " " + name + " (" + file + ") has no hints at all");
                continue;
            }
            seen++;
            String where = type + " " + name + " (" + file + ")";
            for (String key : config.getKeys(false)) {
                require(type, name, key, where, problems);
            }
            ConfigurationSection coefficients = config.getConfigurationSection("coefficients");
            if (coefficients == null) continue;
            for (String group : coefficients.getKeys(false)) {
                ConfigurationSection targets = coefficients.getConfigurationSection(group);
                if (targets == null || !group.equals("players") && !group.equals("entities")) {
                    require(type, name, "coefficients." + group, where, problems);
                    continue;
                }
                for (String entry : targets.getKeys(false)) {
                    // A stat directly below the group is covered by the hint for "coefficients" itself.
                    if (targets.isConfigurationSection(entry) || !attributes.contains(entry)) {
                        require(type, name, "coefficients." + entry, where, problems);
                    }
                }
            }
        }
        return seen;
    }

    private void require(String type, String name, String key, String where, Set<String> problems) {
        if (hints.getAsJsonObject(type).getAsJsonObject(name).has(key)) return;
        JsonObject common = hints.getAsJsonObject("common").getAsJsonObject(key);
        if (common != null) {
            for (JsonElement applies : common.getAsJsonArray("appliesTo")) {
                if (applies.getAsString().equals(type)) return;
            }
        }
        problems.add(where + ": " + key);
    }

    private static void check(String where, JsonObject entries, Set<String> kinds, boolean common, Set<String> problems) {
        for (Map.Entry<String, JsonElement> entry : entries.entrySet()) {
            JsonObject hint = entry.getValue().getAsJsonObject();
            String at = where + ": " + entry.getKey();
            String text = hint.has("hint") ? hint.get("hint").getAsString() : "";
            if (text.isBlank()) problems.add(at + " has no text");
            if (hint.has("kind") && !kinds.contains(hint.get("kind").getAsString())) problems.add(at + " has an unknown kind");
            boolean unused = hint.has("unused") && hint.get("unused").getAsBoolean();
            if (unused != text.startsWith(UNUSED)) problems.add(at + " must be marked unused and start with \"" + UNUSED + "\", or neither");
            if (common && !hint.has("appliesTo")) problems.add(at + " does not say which files it applies to");
        }
    }

    private static Path source(String type, String name) {
        return SOURCES.resolve(type).resolve(name.replace('.', '/') + ".java");
    }

    /** @return the file of the class this one extends, or null if that is not one of ours */
    private static Path parent(Path file, String code) {
        Matcher parent = PARENT.matcher(code);
        if (!parent.find()) return null;
        String name = parent.group(1);
        Path beside = file.resolveSibling(name + ".java");
        if (Files.isRegularFile(beside)) return beside;
        Matcher imported = Pattern.compile("import\\s+de\\.erethon\\.spellbook\\.([\\w.]+)\\." + name + "\\s*;").matcher(code);
        if (!imported.find()) return null;
        Path elsewhere = SOURCES.resolve(imported.group(1).replace('.', '/')).resolve(name + ".java");
        return Files.isRegularFile(elsewhere) ? elsewhere : null;
    }

    private static JsonObject load() {
        InputStream stream = SpellbookHintsTest.class.getClassLoader().getResourceAsStream(RESOURCE);
        if (stream == null) throw new IllegalStateException("Missing " + RESOURCE);
        try (Reader reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        } catch (IOException e) {
            throw new IllegalStateException("Could not read " + RESOURCE, e);
        }
    }

    private static void assertNone(String what, Set<String> problems) {
        assertTrue(problems.isEmpty(), () -> what + ", add them to src/main/resources/" + RESOURCE + ":\n  " + String.join("\n  ", problems));
    }
}
