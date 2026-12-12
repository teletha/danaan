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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.media.Folder;
import tuatha.de.danaan.media.store.Library;
import tuatha.de.danaan.media.store.PhotoImporter;

class DanbooruPostsTest {

    @TempDir
    Path temp;

    @Test
    void postIdsAreRecordedPerTagAndRating() throws Exception {
        Path folder = Files.createDirectories(temp.resolve("photos"));
        try (Library library = new Library(temp.resolve("library.db"))) {
            Folder registered = library.addFolder(folder);
            BufferedImage image = new BufferedImage(32, 24, BufferedImage.TYPE_INT_RGB);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(image, "png", bytes);
            Path file = folder.resolve("post.webp");
            Files.write(file, bytes.toByteArray());
            PhotoImporter.AnalyzedPhoto analyzed = PhotoImporter.analyze(bytes.toByteArray(), "post.webp", 1234);
            long photoId = library.savePhoto(registered.id(), file, bytes.size(), 1234, analyzed, null);

            assertTrue(library.danbooruPostIds("horn/wood", "q").isEmpty());
            library.recordDanbooruPost(photoId, 12345, "q", "horn/wood");
            assertEquals(List.of(12345), library.danbooruPostIds("horn/wood", "q"));
            assertTrue(library.danbooruPostIds("horn/wood", "g").isEmpty());

            library.recordDanbooruPost(photoId, 12346, "q", "horn/wood");
            assertEquals(List.of(12346), library.danbooruPostIds("horn/wood", "q"));

            assertEquals(1, library.clearDanbooruPosts("horn/wood", "q"));
            assertTrue(library.danbooruPostIds("horn/wood", "q").isEmpty());

            library.recordDanbooruPost(photoId, 99000, "g", "horn/wood");
            List<Integer> ids = library.danbooruPostIds("horn/wood", "g");
            assertEquals(99000, ids.get(ids.size() - 1));
            assertEquals(99000, ids.get(0));
        }
    }
}
