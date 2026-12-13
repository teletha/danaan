/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.launcher;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.setting.LauncherSettings.ScanLocation;

class ApplicationIndexTest {

    @TempDir
    Path directory;

    @Test
    void matchesPathFragmentsWhilePreferringFileNamesAndExactPaths() throws Exception {
        Path root = Files.createDirectory(directory.resolve("apps"));
        Path imageTools = Files.createDirectories(root.resolve("Tools/ImageMagick"));
        Path convert = Files.createFile(imageTools.resolve("convert.exe"));
        Path shortcut = Files.createFile(imageTools.resolve("convert.exe.lnk"));
        Path nameMatch = Files.createFile(root.resolve("ImageMagick.cmd"));
        Path script = Files.createFile(root.resolve("maintenance.vbs"));
        Path cache = directory.resolve("apps.txt");
        Files.write(cache, List.of(convert.toString(), shortcut.toString(), nameMatch.toString(), script.toString()));
        LaunchHistory history = new LaunchHistory(directory.resolve("history.txt"), directory.resolve("old-history.txt"));
        history.record(shortcut);

        try (ApplicationIndex index = new ApplicationIndex(cache, directory.resolve("old-apps.txt"),
                () -> List.of(new ScanLocation(root, 4)), history)) {
            CompletableFuture<Void> loaded = new CompletableFuture<>();
            index.start(() -> loaded.complete(null));
            loaded.get(5, TimeUnit.SECONDS);

            assertEquals(List.of(nameMatch, shortcut, convert), index.search("ImageMagick", 30));
            assertEquals(List.of(shortcut, convert), index.search("TOOLS\\IMAGEMAGICK", 30));
            assertEquals(List.of(shortcut, convert), index.search("tools/imagemagick", 30));
            assertEquals(List.of(convert, shortcut), index.search(convert.toString(), 30));
            assertEquals(List.of(script), index.search("maintenance", 30));

            Path archive = Files.createDirectory(root.resolve("Archive"));
            Path archiveTool = Files.createFile(archive.resolve("pack.VBS"));
            Files.createFile(archive.resolve("pack.vbs.txt"));
            CompletableFuture<Void> scanned = new CompletableFuture<>();
            index.rescan(() -> scanned.complete(null));
            scanned.get(5, TimeUnit.SECONDS);
            assertEquals(List.of(archiveTool), index.search("archive", 30));
        }
    }
}
