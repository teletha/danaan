/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.List;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import imagify.Imagify;
import tuatha.de.danaan.media.DanbooruImporter;
import tuatha.de.danaan.media.DanbooruImporter.Post;
import tuatha.de.danaan.media.DanbooruImporter.Rating;
import tuatha.de.danaan.setting.DanbooruSettings;

class DanbooruImporterTest {

    private static final String RESPONSE = """
            [
              {"id":1,"rating":"g","md5":"aaa","file_ext":"jpg","is_pending":false,"is_flagged":false,
               "is_deleted":false,"file_url":"https://cdn/one.jpg","tag_string":"alpha beta"},
              {"id":2,"rating":"g","md5":"bbb","file_ext":"png","is_pending":true,"is_flagged":false,
               "is_deleted":false,"file_url":"https://cdn/two.png","tag_string":"pending"},
              {"id":3,"rating":"s","md5":"ccc","file_ext":"jpg","is_pending":false,"is_flagged":false,
               "is_deleted":false,"file_url":"https://cdn/three.jpg","tag_string":"sensitive"},
              {"id":4,"rating":"e","md5":"ddd","file_ext":"jpg","is_pending":false,"is_flagged":false,
               "is_deleted":false,"file_url":"https://cdn/four.jpg","tag_string":"explicit"},
              {"id":5,"rating":"g","md5":"aaa","file_ext":"jpg","is_pending":false,"is_flagged":false,
               "is_deleted":false,"file_url":"https://cdn/five.jpg","tag_string":"duplicate"},
              {"id":6,"rating":"g","md5":"eee","file_ext":"mp4","is_pending":false,"is_flagged":false,
               "is_deleted":false,"file_url":"https://cdn/six.mp4","tag_string":"video"},
              {"id":7,"rating":"q","md5":"fff","file_ext":"webp","is_pending":false,"is_flagged":false,
               "is_deleted":false,"file_url":"https://cdn/seven.webp","tag_string":"questionable"}
            ]
            """;

    @Test
    void generalFiltersByRatingAndSkipsUnusablePosts() {
        List<Post> posts = DanbooruImporter.parse(RESPONSE, "hatsune_miku", Rating.GENERAL, 30);
        assertEquals(1, posts.size());
        assertEquals("1_aaa.webp", posts.get(0).fileName());
        assertEquals("alpha beta", posts.get(0).tags());
        assertEquals("https://cdn/one.jpg", posts.get(0).bestUrl());
    }

    @Test
    void unfilteredIncludesEveryRatingAndStillSkipsBadPosts() {
        List<Post> posts = DanbooruImporter.parse(RESPONSE, "hatsune_miku", Rating.NONE, 30);
        assertEquals(4, posts.size());
        assertTrue(posts.stream().anyMatch(post -> "e".equals(post.rating())));
        assertTrue(posts.stream().noneMatch(post -> post.id() == 2 || post.id() == 6));
    }

    @Test
    void ratingsAreInclusiveQuestionableQuestionableSensitiveSensitiveGeneralGeneral() {
        List<Post> q = DanbooruImporter.parse(RESPONSE, "hatsune_miku", Rating.QUESTIONABLE, 30);
        assertEquals(3, q.size());
        assertTrue(q.stream().anyMatch(post -> "q".equals(post.rating())));
        assertTrue(q.stream().anyMatch(post -> "s".equals(post.rating())));
        assertTrue(q.stream().anyMatch(post -> "g".equals(post.rating())));
        assertTrue(q.stream().noneMatch(post -> "e".equals(post.rating())));

        List<Post> s = DanbooruImporter.parse(RESPONSE, "hatsune_miku", Rating.SENSITIVE, 30);
        assertEquals(2, s.size());
        assertTrue(s.stream().allMatch(post -> "s".equals(post.rating()) || "g".equals(post.rating())));
    }

    @Test
    void limitIsHonoured() {
        assertEquals(1, DanbooruImporter.parse(RESPONSE, "hatsune_miku", Rating.NONE, 1).size());
    }

    @Test
    void storedPixelsRespectTheLongestEdgeCap() {
        Post large = new Post(1, "g", "aaa", "u", null, "jpg", "tags", 6000, 4000);
        assertEquals(3600 * 2400, large.storedPixels());
        Post small = new Post(2, "g", "bbb", "u", null, "jpg", "tags", 1200, 800);
        assertEquals(1200 * 800, small.storedPixels());
    }

    @Test
    void convertsToWebpAndCapsTheLongestEdge() throws Exception {
        BufferedImage source = new BufferedImage(4000, 2000, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(source, "png", png);

        byte[] webp = DanbooruImporter.convert(png.toByteArray(), 3600);
        assertEquals("RIFF", new String(Arrays.copyOf(webp, 4), java.nio.charset.StandardCharsets.US_ASCII));
        BufferedImage decoded = Imagify.read(webp).toBufferedImage();
        assertEquals(3600, decoded.getWidth());
        assertEquals(1800, decoded.getHeight());
    }

    @Test
    void activeCollectionAndQueueArePersisted() {
        String originalActive = DanbooruSettings.get().active.get();
        String originalQueue = DanbooruSettings.get().queue.get();
        try {
            DanbooruSettings.get().active.set("");
            DanbooruSettings.get().queue.set("");
            assertNull(DanbooruSettings.active());

            DanbooruSettings.setActive("horn/wood", "e", 50);
            DanbooruSettings.Queued active = DanbooruSettings.active();
            assertEquals("horn/wood", active.tag());
            assertEquals("e", active.ratingCode());
            assertEquals(50, active.count());

            DanbooruSettings.enqueue("first", "g", 30);
            DanbooruSettings.enqueue("second", "", 100);
            assertEquals(2, DanbooruSettings.queued().size());
            assertEquals("first", DanbooruSettings.dequeue().tag());
            assertEquals(1, DanbooruSettings.queued().size());

            DanbooruSettings.clearActive();
            assertNull(DanbooruSettings.active());
        } finally {
            DanbooruSettings.get().active.set(originalActive);
            DanbooruSettings.get().queue.set(originalQueue);
        }
    }

    @Test
    void originalTagSurvivesFolderNameSanitizing() {
        String original = DanbooruSettings.get().tags.get();
        try {
            DanbooruSettings.get().tags.set("");
            assertNull(DanbooruSettings.originalTag("horn_wood"));
            DanbooruSettings.rememberTag("horn/wood");
            assertEquals("horn/wood", DanbooruSettings.originalTag("horn_wood"));
            assertEquals("horn/wood", DanbooruSettings.originalTag("horn/wood"));
        } finally {
            DanbooruSettings.get().tags.set(original);
        }
    }

    @Test
    void ratingMetatagsAndDirectoryNamesAreSafe() {
        assertEquals("rating:g", Rating.GENERAL.metatag());
        assertEquals("rating:s", Rating.SENSITIVE.metatag());
        assertEquals("rating:q", Rating.QUESTIONABLE.metatag());
        assertEquals("", Rating.NONE.metatag());
        assertEquals("hatsune_miku", DanbooruImporter.safeTag("hatsune miku"));
        assertEquals("tag", DanbooruImporter.safeTag(""));
        assertEquals("a_b", DanbooruImporter.safeTag("a/b"));
    }
}
