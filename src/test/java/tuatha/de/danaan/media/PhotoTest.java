/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.util.PathUtil;

class PhotoTest {

    @Test
    void uncataloguedVideoKeepsTheFileIdentityButNoCatalogId(@TempDir Path folder) throws Exception {
        Path video = folder.resolve("trip.mp4");
        Files.write(video, "video".getBytes(StandardCharsets.UTF_8));

        Photo photo = Photo.uncataloguedVideo(video);

        assertTrue(photo.isVideo());
        assertTrue(photo.id() < 0);
        assertNull(photo.archiveType());
        assertEquals("trip.mp4", photo.fileName());
        assertEquals("mp4", photo.extension());
        assertEquals(PathUtil.normalize(video), photo.path());
        assertEquals(5, photo.byteSize());
        assertEquals(Files.getLastModifiedTime(video).toMillis(), photo.modifiedAt());
    }

    @Test
    void uncataloguedVideoSurvivesUnreadableAttributes(@TempDir Path folder) {
        Photo photo = Photo.uncataloguedVideo(folder.resolve("missing.mkv"));

        assertTrue(photo.isVideo());
        assertEquals(0, photo.byteSize());
        assertEquals(0, photo.modifiedAt());
    }
}
