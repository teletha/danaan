/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ExtractDialogTest {

    @Test
    void recognisesASingleRootFolder(@TempDir Path folder) throws Exception {
        Path archive = zip(folder.resolve("single.zip"), "root/", "root/a.txt", "root/nested/b.txt");

        ExtractDialog.Contents contents = ExtractDialog.describeContents(archive);

        assertFalse(contents.alert());
        assertTrue(contents.description().contains("単一のルートフォルダ"), contents.description());
        assertTrue(contents.description().contains("root"), contents.description());
        assertEquals("root", contents.detail());
    }

    @Test
    void reportsMultipleTopLevelItems(@TempDir Path folder) throws Exception {
        Path archive = zip(folder.resolve("items.zip"), "one.txt", "two.txt", "sub/", "sub/three.txt");

        ExtractDialog.Contents contents = ExtractDialog.describeContents(archive);

        assertFalse(contents.alert());
        assertTrue(contents.description().contains("複数の項目"), contents.description());
        assertTrue(contents.description().contains("3件"), contents.description());
        assertTrue(contents.description().contains("one.txt"), contents.description());
        assertTrue(contents.description().contains("two.txt"), contents.description());
    }

    @Test
    void reportsASingleFileAndAnEmptyArchive(@TempDir Path folder) throws Exception {
        ExtractDialog.Contents single = ExtractDialog.describeContents(zip(folder.resolve("one.zip"), "only.txt"));
        assertTrue(single.description().contains("1件のファイル"), single.description());
        assertTrue(single.description().contains("only.txt"), single.description());

        ExtractDialog.Contents empty = ExtractDialog.describeContents(zip(folder.resolve("empty.zip")));
        assertEquals("空のアーカイブです。", empty.description());
    }

    @Test
    void reportsAnUnreadableArchive(@TempDir Path folder) throws Exception {
        Path broken = folder.resolve("broken.zip");
        Files.writeString(broken, "not an archive");

        ExtractDialog.Contents contents = ExtractDialog.describeContents(broken);

        assertTrue(contents.alert());
        assertTrue(contents.description().contains("読み取れません"), contents.description());
    }

    @Test
    void defaultDestinationAddsArchiveFolderOnlyWhenContentsAreNotASingleRootFolder(@TempDir Path root) throws Exception {
        Path folder = Files.createDirectories(root.resolve("archives"));
        Path single = zip(folder.resolve("single.zip"), "root/", "root/a.txt");
        Path multiple = zip(folder.resolve("photos.zip"), "one.txt", "two.txt");
        Path singleFile = zip(folder.resolve("only.zip"), "only.txt");

        Path expectedFolder = folder.toAbsolutePath().normalize();
        assertEquals(expectedFolder, ExtractDialog.destinationFor(single, "single.zip",
                ExtractDialog.describeContents(single).layout()));
        assertEquals(expectedFolder.resolve("photos"), ExtractDialog.destinationFor(multiple, "photos.zip",
                ExtractDialog.describeContents(multiple).layout()));
        assertEquals(expectedFolder.resolve("only"), ExtractDialog.destinationFor(singleFile, "only.zip",
                ExtractDialog.describeContents(singleFile).layout()));
    }

    private static Path zip(Path archive, String... entries) throws IOException {
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (String entry : entries) {
                zip.putNextEntry(new ZipEntry(entry));
                if (!entry.endsWith("/")) {
                    zip.write(entry.getBytes(StandardCharsets.UTF_8));
                }
                zip.closeEntry();
            }
        }
        return archive;
    }
}
