/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.attribute.FileTime;
import java.util.Comparator;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.file.WindowsDirectory;

/** Exercises the native structure layout and pathname handling with real Windows files. */
@EnabledOnOs(OS.WINDOWS)
class WindowsDirectoryTest {

    @Test
    void readsNamesAndAttributesInTheSameListing(@TempDir Path directory) throws Exception {
        clear(directory);
        Path file = Files.write(directory.resolve("日本語📷.jpg"), new byte[37]);
        Files.setLastModifiedTime(file, FileTime.fromMillis(1_700_000_123_456L));
        Files.getFileAttributeView(file, DosFileAttributeView.class).setHidden(true);
        Files.createDirectory(directory.resolve("subfolder"));

        var items = WindowsDirectory.list(directory);
        assertNotNull(items);
        var byName = items.stream().collect(Collectors.toMap(WindowsDirectory.Item::name, Function.identity()));
        assertEquals(2, byName.size());
        var picture = byName.get("日本語📷.jpg");
        assertNotNull(picture);
        assertEquals(37L, picture.size());
        var expected = Files.readAttributes(file, BasicFileAttributes.class);
        assertEquals(expected.lastModifiedTime().toMillis(), picture.modified());
        assertEquals(expected.lastModifiedTime(), picture.lastModifiedTime());
        assertEquals(expected.lastAccessTime(), picture.lastAccessTime());
        assertEquals(expected.creationTime(), picture.creationTime());
        assertTrue(picture.hidden());
        assertTrue(picture.isRegularFile());
        assertFalse(picture.isDirectory());
        assertTrue(byName.get("subfolder").isDirectory());
    }

    @Test
    void handlesLongPathsAndEmptyDirectories(@TempDir Path directory) throws Exception {
        clear(directory);
        Path longDirectory = Files.createDirectories(directory.resolve("long".repeat(36)).resolve("folder".repeat(24)));
        assertTrue(longDirectory.toString().length() > 260);
        assertEquals(0, WindowsDirectory.list(longDirectory).size());
        Files.writeString(longDirectory.resolve("note.txt"), "content");
        assertEquals("note.txt", WindowsDirectory.list(longDirectory).getFirst().name());
    }

    @Test
    void honorsCancellation(@TempDir Path directory) {
        Thread.currentThread().interrupt();
        try {
            assertThrows(InterruptedException.class, () -> WindowsDirectory.list(directory));
        } finally {
            Thread.interrupted();
        }
    }

    /**
     * JUnit hands the same {@code @TempDir} to antibug's power-assert rerun. Start from an empty
     * directory so the retry reproduces the real failure instead of colliding with the first run's
     * files.
     */
    private static void clear(Path directory) throws IOException {
        try (var paths = Files.walk(directory)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                if (!path.equals(directory)) {
                    Files.deleteIfExists(path);
                }
            }
        }
    }
}
