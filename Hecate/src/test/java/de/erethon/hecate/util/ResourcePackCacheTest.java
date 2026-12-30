package de.erethon.hecate.util;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class ResourcePackCacheTest {

    @TempDir
    Path folder;

    private Path file(String name, String content, long time) throws IOException {
        Path file = Files.writeString(folder.resolve(name), content);
        Files.setLastModifiedTime(file, FileTime.fromMillis(time));
        return file;
    }

    @Test
    void theStateOnlyChangesWithTheFiles() throws IOException {
        Path release = file("release.zip", "release", 1000);
        Path fragment = file("atlas.zip", "map", 1000);
        String before = ResourcePackCache.state(release, List.of(fragment));
        assertEquals(before, ResourcePackCache.state(release, List.of(fragment)));
        assertNotEquals(before, ResourcePackCache.state(release, List.of()));
        assertNotEquals(before, ResourcePackCache.state(release, List.of(fragment, file("mobs.zip", "mobs", 1000))));
        file("atlas.zip", "new", 2000);
        assertNotEquals(before, ResourcePackCache.state(release, List.of(fragment)));
        file("atlas.zip", "longer", 1000);
        assertNotEquals(before, ResourcePackCache.state(release, List.of(fragment)));
    }
}
