/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.store;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.media.Folder;
import tuatha.de.danaan.media.store.ImageHashes;
import tuatha.de.danaan.media.store.Library;
import tuatha.de.danaan.media.store.PhotoImporter;

class SimilarPhotosTest {

    @TempDir
    Path temp;

    @Test
    void findsSimilarPhotosOnlyInTheSameFolder() throws Exception {
        Path firstFolder = Files.createDirectories(temp.resolve("first"));
        Path secondFolder = Files.createDirectories(temp.resolve("second"));
        try (Library library = new Library(temp.resolve("library.db"))) {
            Folder first = library.addFolder(firstFolder);
            Folder second = library.addFolder(secondFolder);
            long source = save(library, firstFolder, first, "source.png", striped(400, 300));
            long sibling = save(library, firstFolder, first, "sibling.png", striped(400, 300));
            long different = save(library, firstFolder, first, "different.png", plain(200, 150));
            long duplicate = save(library, firstFolder, first, "duplicate.png", striped(400, 300));
            long otherFolder = save(library, secondFolder, second, "copy.png", striped(200, 150));

            assertEquals(sibling, library.similarPhotos(source, ImageHashes.DEFAULT_MAX_DISTANCE, 10).stream().findFirst().orElse(-1L));
            assertTrue(library.similarPhotos(source, ImageHashes.DEFAULT_MAX_DISTANCE, 10).contains(sibling));
            assertTrue(library.similarPhotos(source, ImageHashes.DEFAULT_MAX_DISTANCE, 10).stream().noneMatch(id -> id == otherFolder));
            assertTrue(library.similarPhotos(source, ImageHashes.DEFAULT_MAX_DISTANCE, 10).stream().noneMatch(id -> id == different));

            long hash = ImageHashes.dHash(library.thumbnail(source).orElseThrow().data());
            assertEquals(source, library.findNearDuplicate(firstFolder, hash, ImageHashes.DUPLICATE_DISTANCE));
            assertEquals(-1, library.findNearDuplicate(secondFolder, hash, ImageHashes.DUPLICATE_DISTANCE));
            List<Long> folderDuplicates = library.duplicateIdsInFolder(first.id(), ImageHashes.DEFAULT_MAX_DISTANCE);
            int grouped = 0;
            for (long id : new long[] {source, sibling, duplicate}) {
                if (folderDuplicates.contains(id)) {
                    grouped++;
                }
            }
            assertTrue(grouped >= 2);
            assertFalse(folderDuplicates.contains(different));
            assertFalse(folderDuplicates.contains(otherFolder));
        }
    }

    private static long save(Library library, Path folder, Folder registered, String name, BufferedImage image)
            throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(image, "png", bytes);
        Path file = folder.resolve(name);
        Files.write(file, bytes.toByteArray());
        PhotoImporter.AnalyzedPhoto analyzed = PhotoImporter.analyze(bytes.toByteArray(), name, 1234);
        return library.savePhoto(registered.id(), file, bytes.size(), 1234, analyzed, null);
    }

    private static BufferedImage striped(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int value = (x / 20 + y / 20) % 2 == 0 ? 20 : 235;
                image.setRGB(x, y, 0xFF000000 | value << 16 | value << 8 | value);
            }
        }
        return image;
    }

    private static BufferedImage plain(int width, int height) {
        return new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    }
}
