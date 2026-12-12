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

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.BooleanSupplier;
import java.util.logging.Logger;

import imagify.Imagify;
import imagify.ImageFormat;
import kiss.I;
import kiss.JSON;

/** Reads post metadata and pictures from Danbooru's public JSON API. */
public final class DanbooruImporter {

    private static final Logger LOG = Logger.getLogger(DanbooruImporter.class.getName());

    /** Base API URL; tests can point this at testbooru.donmai.us. */
    private static final String BASE = System.getProperty("danaan.danbooru.base", "https://danbooru.donmai.us");

    private static final String USER_AGENT = System.getProperty("danaan.danbooru.userAgent",
            "DanaanDanbooru/1.0 (local library client)");

    /** Delay between metadata requests; image downloads use the shorter one below. */
    private static final long REQUEST_DELAY_MS = Long.getLong("danaan.danbooru.delayMs", 1000);

    private static final long DOWNLOAD_DELAY_MS = Long.getLong("danaan.danbooru.downloadDelayMs", 150);

    private static final int MAX_RETRIES = 3;

    private static final HttpClient CLIENT = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL)
            .connectTimeout(Duration.ofSeconds(20)).build();

    private static final Set<String> IMAGE_EXTENSIONS = Set.of("jpg", "jpeg", "png", "webp", "gif");

    /** Longest edge of a stored picture; the aspect ratio is preserved. */
    public static final int MAX_EDGE = Integer.getInteger("danaan.danbooru.maxEdge", 3600);

    /** Stored format: WebP at quality 85 with encoder effort 6. */
    private static final ImageFormat WEBP = ImageFormat.WEBP.compressionMethod(6);

    private static final double WEBP_QUALITY = 0.85;

    private DanbooruImporter() {
    }

    /** Rating metatag offered at download time; {@code NONE} omits the filter. */
    public enum Rating {
        GENERAL("g", "g (general)"), SENSITIVE("s", "s (sensitive)"), QUESTIONABLE("q", "q (questionable)"), NONE("", "指定なし");

        private final String code;
        private final String label;

        Rating(String code, String label) {
            this.code = code;
            this.label = label;
        }

        public String code() {
            return code;
        }

        /** Resolves a stored rating code, defaulting to the unfiltered choice. */
        public static Rating fromCode(String code) {
            for (Rating value : values()) {
                if (value.code.equals(code)) {
                    return value;
                }
            }
            return NONE;
        }

        @Override
        public String toString() {
            return label;
        }

        /** The metatag to append to a search, or an empty string when unfiltered. */
        public String metatag() {
            return code.isEmpty() ? "" : "rating:" + code;
        }
    }

    /** One usable post from a search result. */
    public record Post(int id, String rating, String md5, String fileUrl, String largeFileUrl, String ext, String tags,
            int width, int height) {

        /** A unique, filesystem-safe name carrying the post id so re-runs can be skipped. */
        public String fileName() {
            String safeMd5 = md5 == null || md5.isBlank() ? "0" : md5.replaceAll("[^a-zA-Z0-9]", "");
            return id + "_" + safeMd5 + ".webp";
        }

        /** Pixel count of the stored WebP after the longest edge is capped. */
        public long storedPixels() {
            double scale = Math.min(1, MAX_EDGE / (double) Math.max(1, Math.max(width, height)));
            return Math.max(1, Math.round(width * scale)) * Math.max(1, Math.round(height * scale));
        }

        /** The original picture, falling back to the site's large sample when unavailable. */
        public String bestUrl() {
            return fileUrl == null || fileUrl.isBlank() ? largeFileUrl : fileUrl;
        }
    }

    /** Makes a tag safe to use as one directory name below the Danbooru root. */
    public static String safeTag(String value) {
        String safe = value == null ? "" : value.trim().replaceAll("[^a-zA-Z0-9_-]", "_");
        return safe.isEmpty() ? "tag" : safe;
    }

    /** Searches one tag and returns at most {@code limit} usable posts. */
    public static List<Post> search(String tag, Rating rating, int limit) throws IOException, InterruptedException {
        return fetch(tag, rating, limit, "", 0, () -> false);
    }

    /**
     * Searches one tag, optionally continuing before a previously collected post id. Danbooru's
     * {@code page=b<id>} keeps the continuation stable even when newer posts arrive.
     */
    public static List<Post> search(String tag, Rating rating, int limit, long beforeId)
            throws IOException, InterruptedException {
        return search(tag, rating, limit, beforeId, () -> false);
    }

    /** Same search, checking {@code cancelled} between pages so a running task can be stopped. */
    public static List<Post> search(String tag, Rating rating, int limit, long beforeId, BooleanSupplier cancelled)
            throws IOException, InterruptedException {
        return fetch(tag, rating, limit, "", beforeId, cancelled);
    }

    /** Searches only posts newer than a previously seen id, so new uploads are not missed. */
    public static List<Post> searchAfter(String tag, Rating rating, int limit, long afterId)
            throws IOException, InterruptedException {
        return searchAfter(tag, rating, limit, afterId, () -> false);
    }

    /** Same new-post search, checking {@code cancelled} between pages. */
    public static List<Post> searchAfter(String tag, Rating rating, int limit, long afterId, BooleanSupplier cancelled)
            throws IOException, InterruptedException {
        return fetch(tag, rating, limit, " id:>" + afterId, 0, cancelled);
    }

    private static List<Post> fetch(String tag, Rating rating, int limit, String extra, long beforeId,
            BooleanSupplier cancelled) throws IOException, InterruptedException {
        if (tag == null || tag.isBlank()) {
            throw new IllegalArgumentException("A tag is required");
        }
        StringBuilder query = new StringBuilder(tag.trim());
        query.append(extra);
        String encoded = URLEncoder.encode(query.toString(), StandardCharsets.UTF_8);
        List<Post> posts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        long cursor = beforeId;
        // One API request returns at most 200 posts; larger batches walk older pages.
        for (int page = 0; posts.size() < limit && page < 20 && !cancelled.getAsBoolean(); page++) {
            String url = BASE + "/posts.json?tags=" + encoded + "&limit=200&page="
                    + (cursor > 0 ? "b" + cursor : "1");
            List<Post> batch = parse(get(url), tag, rating, limit - posts.size());
            if (batch.isEmpty()) {
                break;
            }
            for (Post post : batch) {
                String key = post.md5() == null || post.md5().isBlank() ? "id:" + post.id() : post.md5();
                if (seen.add(key)) {
                    posts.add(post);
                }
            }
            cursor = batch.get(batch.size() - 1).id();
        }
        return posts;
    }

    /** Parses one API response into usable posts; separated so filtering can be tested offline. */
    public static List<Post> parse(String body, String tag, Rating rating, int limit) {
        List<Post> posts = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (JSON item : I.json(body).find("*")) {
            String itemRating = item.text("rating");
            if (itemRating == null) {
                continue;
            }
            if (!ratingAllows(rating, itemRating)) {
                continue;
            }
            if (isTrue(item.text("is_pending")) || isTrue(item.text("is_flagged")) || isTrue(item.text("is_deleted"))) {
                continue;
            }
            String ext = normalizeExtension(item.text("file_ext"));
            if (ext == null) {
                continue;
            }
            String id = item.text("id");
            int number;
            try {
                number = Integer.parseInt(id);
            } catch (NumberFormatException error) {
                continue;
            }
            String md5 = item.text("md5");
            String key = md5 == null || md5.isBlank() ? "id:" + number : md5;
            if (!seen.add(key)) {
                continue;
            }
            String tags = item.text("tag_string");
            posts.add(new Post(number, itemRating, md5, item.text("file_url"), item.text("large_file_url"), ext,
                    tags == null ? tag.trim() : tags, integer(item.text("image_width")), integer(item.text("image_height"))));
            if (posts.size() >= limit) {
                break;
            }
        }
        return posts;
    }

    /** Downloads one post, resizes and re-encodes it to WebP before saving. */
    public static void download(Post post, Path target) throws IOException, InterruptedException {
        download(post, target, () -> false);
    }

    /** Downloads one post, checking for cancellation before and after the network read. */
    public static void download(Post post, Path target, BooleanSupplier cancelled)
            throws IOException, InterruptedException {
        if (cancelled.getAsBoolean()) {
            throw new CancellationException("Download cancelled for post " + post.id());
        }
        String url = post.bestUrl();
        if (url == null || url.isBlank()) {
            throw new IOException("No image URL for post " + post.id());
        }
        Path temporary = target.resolveSibling(target.getFileName() + ".part");
        try {
            byte[] encoded = convert(getBytes(url, DOWNLOAD_DELAY_MS), MAX_EDGE);
            if (cancelled.getAsBoolean()) {
                throw new CancellationException("Download cancelled for post " + post.id());
            }
            Files.createDirectories(target.getParent());
            Files.write(temporary, encoded);
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** Decodes, optionally downscales to the longest edge, and writes a WebP at the fixed quality. */
    public static byte[] convert(byte[] encoded, int maxEdge) throws IOException {
        Imagify image = Imagify.read(encoded).toStillImage();
        if (maxEdge > 0 && Math.max(image.width(), image.height()) > maxEdge) {
            image = image.resizeToFit(maxEdge);
        }
        return image.writeToBytes(WEBP, WEBP_QUALITY);
    }

    private static String get(String url) throws IOException, InterruptedException {
        return new String(getBytes(url), StandardCharsets.UTF_8);
    }

    private static byte[] getBytes(String url) throws IOException, InterruptedException {
        return getBytes(url, REQUEST_DELAY_MS);
    }

    private static byte[] getBytes(String url, long delayMs) throws IOException, InterruptedException {
        HttpClient client = CLIENT;
        for (int attempt = 0; ; attempt++) {
            if (delayMs > 0) {
                Thread.sleep(delayMs);
            }
            HttpRequest request = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(60))
                    .header("User-Agent", USER_AGENT).GET().build();
            HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
            int status = response.statusCode();
            if (status == 200) {
                return response.body();
            }
            if (status == 410) {
                throw new IOException("Danbooru pagination limit reached");
            }
            if ((status == 429 || status == 503) && attempt < MAX_RETRIES) {
                long seconds = retryAfter(response.headers().firstValue("Retry-After").orElse(null));
                LOG.warning("Danbooru throttled the request (" + status + "), retrying in " + seconds + "s");
                Thread.sleep(Duration.ofSeconds(seconds));
                continue;
            }
            throw new IOException("Danbooru returned HTTP " + status);
        }
    }

    private static long retryAfter(String header) {
        if (header != null) {
            try {
                return Math.max(1, Math.min(60, Long.parseLong(header.trim())));
            } catch (NumberFormatException ignored) {
                // Fall through to a conservative default.
            }
        }
        return 5;
    }

    /** Ratings are inclusive: q accepts q/s/g, s accepts s/g, g only g, unfiltered accepts all. */
    private static boolean ratingAllows(Rating rating, String itemRating) {
        if (rating == null || Rating.NONE.equals(rating)) {
            return true;
        }
        return switch (rating) {
        case QUESTIONABLE -> "q".equals(itemRating) || "s".equals(itemRating) || "g".equals(itemRating);
        case SENSITIVE -> "s".equals(itemRating) || "g".equals(itemRating);
        case GENERAL -> "g".equals(itemRating);
        case NONE -> true;
        };
    }

    private static boolean isTrue(String value) {
        return value != null && Boolean.parseBoolean(value.toLowerCase(Locale.ROOT));
    }

    private static int integer(String value) {
        try {
            return value == null ? 0 : Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static String normalizeExtension(String value) {
        if (value == null) {
            return null;
        }
        String ext = value.trim().toLowerCase(Locale.ROOT);
        if (ext.startsWith(".")) {
            ext = ext.substring(1);
        }
        return IMAGE_EXTENSIONS.contains(ext) ? ext : null;
    }
}
