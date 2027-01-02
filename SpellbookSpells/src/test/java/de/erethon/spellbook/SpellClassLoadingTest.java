package de.erethon.spellbook;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** The server loads the skill classes before the plugin exists. One that needs it there stops Hecate from starting. */
class SpellClassLoadingTest {

    private static final Path SOURCES = Path.of("src/main/java");

    @Test
    void skillsLoadWithoutThePlugin() throws IOException {
        List<String> needPlugin = new ArrayList<>();
        try (Stream<Path> files = Files.walk(SOURCES.resolve("de/erethon/spellbook"))) {
            for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                String name = SOURCES.relativize(file).toString().replace('\\', '/').replace('/', '.').replaceAll("\\.java$", "");
                if (!name.contains(".spells.") && !name.contains(".traits.") && !name.contains(".effects.")) continue;
                try {
                    Class.forName(name);
                } catch (Throwable problem) {
                    Throwable cause = problem.getCause() == null ? problem : problem.getCause();
                    if (String.valueOf(cause.getMessage()).contains("Spellbook.getInstance()")) needPlugin.add(name);
                }
            }
        }
        assertEquals(List.of(), needPlugin);
    }
}
