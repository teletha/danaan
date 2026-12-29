/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import psychopath.Locator;
import tuatha.de.danaan.file.FileRename.Change;
import tuatha.de.danaan.media.Folder;
import tuatha.de.danaan.media.PhotoFilter;
import tuatha.de.danaan.media.scan.LibraryScanner;
import tuatha.de.danaan.media.store.Archives;
import tuatha.de.danaan.media.store.Library;
import tuatha.de.danaan.util.ArchiveSettings;

class ArchivesTest {

    @Test
    void readsImagesFromZipAnd7z(@TempDir Path directory) throws Exception {
        byte[] jpeg = jpeg();
        Path zip = directory.resolve("album.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(zip))) {
            output.putNextEntry(new ZipEntry("notes.txt"));
            output.write("not an image".getBytes());
            output.closeEntry();
            output.putNextEntry(new ZipEntry("nested/photo.jpg"));
            output.write(jpeg);
            output.closeEntry();
        }
        Path seven = directory.resolve("album.7z");
        writeSevenZip(seven, "photos/photo.jpg", jpeg);

        assertTrue(Archives.isArchive(zip));
        assertTrue(Archives.isArchive(seven));
        assertEquals(Archives.PSYCHO, Archives.type(zip));
        assertEquals(Archives.PSYCHO, Archives.type(seven));

        assertEquals(1, Archives.entries(zip).size());
        assertEquals("nested/photo.jpg", Archives.entries(zip).getFirst().name());
        assertEquals(1, Archives.entries(seven).size());
        assertEquals("photos/photo.jpg", Archives.entries(seven).getFirst().name());

        assertEquals(jpeg.length, Archives.read(zip, Archives.PSYCHO, "nested/photo.jpg").length);
        assertEquals(jpeg.length, Archives.read(seven, Archives.PSYCHO, "photos/photo.jpg").length);
    }

    @Test
    void entryPathsStayInsideTheArchive(@TempDir Path directory) {
        Path archive = directory.resolve("album.zip");
        Path entry = Archives.entryPath(archive, "../../photos/photo.jpg");
        assertTrue(entry.startsWith(archive));
        assertFalse(entry.toString().contains(".."));
    }

    @Test
    void displayNameDropsOnlyTheArchiveExtension() {
        assertEquals("album", Archives.displayName(Path.of("photos", "album.zip")));
        assertEquals("album", Archives.displayName(Path.of("photos", "album.7z")));
        assertEquals("album.v2", Archives.displayName(Path.of("photos", "album.v2.ZIP")));
        assertEquals("album.jpg", Archives.displayName(Path.of("photos", "album.jpg")));
        assertEquals("photos", Archives.displayName(Path.of("photos")));
    }

    @Test
    void eachArchiveBecomesItsOwnFolder(@TempDir Path directory) throws Exception {
        Path first = directory.resolve("first.zip");
        Path second = directory.resolve("second.zip");
        writeZip(first, "a.jpg");
        writeZip(second, "b.jpg");
        boolean original = ArchiveSettings.scanArchives();
        try {
            ArchiveSettings.scanArchives(true);
            try (Library library = new Library(directory.resolve("library.db"));
                    LibraryScanner scanner = new LibraryScanner(library)) {
                scanner.addFolder(directory);
                assertTrue(scanner.awaitIdle(Duration.ofSeconds(30)));

                List<Folder> folders = library.folders();
                assertEquals(3, folders.size(), "the root and one folder per archive");
                assertEquals(2, folders.stream().filter(folder -> !folder.explicit()).count());
                assertTrue(folders.stream().anyMatch(folder -> folder.name().equals("first")));
                assertTrue(folders.stream().anyMatch(folder -> folder.name().equals("second")));
                assertTrue(folders.stream().noneMatch(folder -> folder.name().endsWith(".zip")));
                assertEquals(1, library.photos(PhotoFilter.all()).stream()
                        .filter(photo -> photo.folderPath().endsWith("first.zip")).count());
                assertEquals(1, library.photos(PhotoFilter.all()).stream()
                        .filter(photo -> photo.folderPath().endsWith("second.zip")).count());

                // A repeated scan must not prune the folders which are not real directories.
                scanner.scanAll();
                assertTrue(scanner.awaitIdle(Duration.ofSeconds(30)));
                assertEquals(3, library.folders().size());

                String entry = "a.jpg";
                var before = library.photo(Archives.entryPath(first, entry));
                library.setFavorite(before.id(), true);
                Path renamed = first.resolveSibling("renamed.zip");
                scanner.renameFiles(List.of(new Change(first, renamed)));
                var after = library.photo(Archives.entryPath(renamed, entry));
                assertEquals(before.id(), after.id());
                assertEquals(before.folderId(), after.folderId());
                assertEquals(renamed, after.origin());
                assertTrue(after.favorite());
                assertTrue(Archives.read(after.origin(), after.archiveType(), entry).length > 0);
            }
        } finally {
            ArchiveSettings.scanArchives(original);
        }
    }

    private static void writeZip(Path file, String entry) throws Exception {
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(file))) {
            output.putNextEntry(new ZipEntry(entry));
            output.write(jpeg());
            output.closeEntry();
        }
    }

    /** Builds the 7z fixture through psychopath, the same engine the application uses. */
    private static void writeSevenZip(Path file, String entry, byte[] bytes) throws Exception {
        Path source = Files.createTempDirectory("danaan-7z-source-");
        try {
            Path item = source.resolve(entry);
            Files.createDirectories(item.getParent());
            Files.write(item, bytes);
            Locator.directory(source).observePackingTo(Locator.file(file), option -> option.strip()).to(ignored -> {
            });
        } finally {
            delete(source);
        }
    }

    private static void delete(Path path) throws Exception {
        if (Files.isDirectory(path)) {
            try (var children = Files.list(path)) {
                for (Path child : children.toList()) {
                    delete(child);
                }
            }
        }
        Files.deleteIfExists(path);
    }

    private static byte[] jpeg() throws Exception {
        BufferedImage image = new BufferedImage(32, 24, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                image.setRGB(x, y, new Color(120, 60 + x * 3, 40 + y * 6).getRGB());
            }
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", bytes);
        return bytes.toByteArray();
    }
}
