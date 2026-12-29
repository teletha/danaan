/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.sync;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.MemoryCacheImageInputStream;

import tuatha.de.danaan.terminal.ui.ConsoleBackgrounds;
import tuatha.de.danaan.util.ImageTransforms;

/**
 * Local cache of console backgrounds which can be synchronized by their content hash.
 * <p>
 * User sources are read only. Every cached picture is normalized, reduced to at most
 * pixels on each edge, encoded as PNG or JPEG and stored under its SHA-256.
 * </p>
 */
final class BackgroundAssets {

    static final String DEFAULT_SOURCE = "images/console-background.jpg";

    static final String DEFAULT = "default";

    static final String NONE = "none";

    static final int MAX_BYTES = 8 * 1024 * 1024;

    private static final int MAX_EDGE = 3840;

    private static final String CACHE_SUFFIX = ".img";

    private static final int SOURCE_CACHE_LIMIT = 64;

    private static final Pattern HASH = Pattern.compile("[0-9a-f]{64}");

    private static final HexFormat HEX = HexFormat.of();

    private final Path directory;

    private final Map<String, CachedSource> sources = new LinkedHashMap<>();

    BackgroundAssets(Path directory) {
        this.directory = Objects.requireNonNull(directory, "directory").toAbsolutePath().normalize();
    }

    static boolean valid(String reference) {
        return DEFAULT.equals(reference) || NONE.equals(reference) || isImage(reference);
    }

    static boolean isImage(String reference) {
        return reference != null && HASH.matcher(reference).matches();
    }

    /**
     * Resolves a user source to a reference token, caching encoded pictures under their hash.
     * <p>
     * Repeated calls for an unchanged source use the remembered hash and the existing cache
     * entry without decoding or encoding the original again.
     * </p>
     */
    String reference(String source) throws IOException {
        if (source == null || source.isBlank()) {
            return NONE;
        }
        String value = source.strip();
        if (value.isEmpty()) {
            return NONE;
        }
        if (DEFAULT.equals(value) || DEFAULT_SOURCE.equals(value) || DEFAULT_SOURCE.equals(value.replace('\\', '/'))) {
            return DEFAULT;
        }
        if (NONE.equals(value)) {
            return NONE;
        }
        if (isImage(value) && contains(value)) {
            return value;
        }
        String cached = cachedReference(value);
        if (cached != null) {
            return cached;
        }
        FileStamp stamp = stampSource(value);
        CachedSource known = knownSource(value);
        if (known != null && Objects.equals(known.stamp, stamp) && contains(known.hash)) {
            return known.hash;
        }
        BufferedImage image = ConsoleBackgrounds.load(value);
        if (image == null || image.getWidth() <= 0 || image.getHeight() <= 0) {
            throw new IOException("Background image could not be read.");
        }
        byte[] encoded = encode(image);
        String reference = hash(encoded);
        if (!contains(reference)) {
            install(cachePath(reference), encoded);
        }
        rememberSource(value, new CachedSource(reference, stamp));
        return reference;
    }

    /** Returns the source to give the console for a reference, or an empty string to hide it. */
    String source(String reference) throws IOException {
        if (reference == null || reference.isBlank() || NONE.equals(reference)) {
            return "";
        }
        if (DEFAULT.equals(reference)) {
            return DEFAULT_SOURCE;
        }
        if (!isImage(reference)) {
            throw new IOException("Invalid background reference.");
        }
        if (!contains(reference)) {
            throw new IOException("Background image is not available.");
        }
        return cachePath(reference).toString();
    }

    boolean contains(String reference) {
        if (!isImage(reference)) {
            return false;
        }
        try {
            byte[] data = readBounded(cachePath(reference));
            return reference.equals(hash(data)) && validImage(data);
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }

    byte[] bytes(String reference) throws IOException {
        if (!isImage(reference)) {
            throw new IOException("Invalid background reference.");
        }
        byte[] data = readBounded(cachePath(reference));
        if (!hash(data).equals(reference)) {
            throw new IOException("Background image does not match its reference.");
        }
        validateImage(data);
        return data;
    }

    void accept(String reference, byte[] bytes) throws IOException {
        if (!isImage(reference)) {
            throw new IOException("Invalid background reference.");
        }
        if (bytes == null || bytes.length == 0) {
            throw new IOException("Background image is empty.");
        }
        if (bytes.length > MAX_BYTES) {
            throw new IOException("Background image is too large.");
        }
        if (!hash(bytes).equals(reference)) {
            throw new IOException("Background image does not match its reference.");
        }
        validateImage(bytes);
        if (contains(reference)) {
            return;
        }
        validateImageFully(bytes);
        install(cachePath(reference), bytes);
    }

    private String cachedReference(String source) {
        Path path;
        try {
            path = Path.of(source).toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            return null;
        }
        if (!directory.equals(path.getParent())) {
            return null;
        }
        Path name = path.getFileName();
        if (name == null) {
            return null;
        }
        String filename = name.toString();
        if (!filename.endsWith(CACHE_SUFFIX)) {
            return null;
        }
        String candidate = filename.substring(0, filename.length() - CACHE_SUFFIX.length());
        return isImage(candidate) && contains(candidate) ? candidate : null;
    }

    private CachedSource knownSource(String source) {
        synchronized (sources) {
            return sources.get(source);
        }
    }

    private void rememberSource(String source, CachedSource value) {
        synchronized (sources) {
            sources.put(source, value);
            if (sources.size() > SOURCE_CACHE_LIMIT) {
                Iterator<Map.Entry<String, CachedSource>> iterator = sources.entrySet().iterator();
                iterator.next();
                iterator.remove();
            }
        }
    }

    private static FileStamp stampSource(String source) {
        Path path;
        try {
            path = Path.of(source);
        } catch (RuntimeException e) {
            return null;
        }
        try {
            Path candidate = path;
            while (candidate != null && !Files.exists(candidate)) {
                candidate = candidate.getParent();
            }
            if (candidate == null || !Files.isRegularFile(candidate)) {
                return null;
            }
            BasicFileAttributes attributes = Files.readAttributes(candidate, BasicFileAttributes.class);
            return new FileStamp(attributes.size(), attributes.lastModifiedTime());
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private Path cachePath(String reference) throws IOException {
        if (!isImage(reference)) {
            throw new IOException("Invalid background reference.");
        }
        Path target = directory.resolve(reference + CACHE_SUFFIX).normalize();
        if (!directory.equals(target.getParent())) {
            throw new IOException("Invalid background cache path.");
        }
        return target;
    }

    private static byte[] encode(BufferedImage source) throws IOException {
        BufferedImage reduced = reduce(source);
        boolean transparent = ImageTransforms.hasTransparency(reduced);
        BufferedImage current = transparent ? toArgb(reduced) : ImageTransforms.toOpaque(reduced);
        while (true) {
            byte[] encoded = write(current, transparent ? "png" : "jpg");
            if (encoded.length <= MAX_BYTES) {
                return encoded;
            }
            int longest = Math.max(current.getWidth(), current.getHeight());
            if (longest <= 1) {
                throw new IOException("Background image cannot fit within the size limit.");
            }
            int next = Math.max(1, longest * 3 / 4);
            if (next >= longest) {
                next = longest - 1;
            }
            current = ImageTransforms.scale(current, next);
            current = transparent ? toArgb(current) : ImageTransforms.toOpaque(current);
        }
    }

    private static BufferedImage reduce(BufferedImage source) {
        if (source.getWidth() <= MAX_EDGE && source.getHeight() <= MAX_EDGE) {
            return source;
        }
        BufferedImage stepped = ImageTransforms.downscale(source, MAX_EDGE * 2);
        return ImageTransforms.scale(stepped, MAX_EDGE);
    }

    private static BufferedImage toArgb(BufferedImage source) {
        if (source.getType() == BufferedImage.TYPE_INT_ARGB) {
            return source;
        }
        BufferedImage target = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Src);
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static byte[] write(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (!ImageIO.write(image, format, output)) {
            throw new IOException("No image writer is available for " + format + ".");
        }
        return output.toByteArray();
    }

    private static boolean validImage(byte[] bytes) {
        try {
            validateImage(bytes);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private static void validateImage(byte[] bytes) throws IOException {
        validateImage(bytes, false);
    }

    private static void validateImageFully(byte[] bytes) throws IOException {
        validateImage(bytes, true);
    }

    private static void validateImage(byte[] bytes, boolean decode) throws IOException {
        try (ImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new IOException("Background data is not a recognized image.");
            }
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!"png".equals(format) && !"jpeg".equals(format) && !"jpg".equals(format)) {
                    throw new IOException("Background image format is not supported.");
                }
                reader.setInput(input, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > MAX_EDGE || height > MAX_EDGE) {
                    throw new IOException("Background image dimensions are outside the allowed range.");
                }
                if (decode) {
                    reader.read(0);
                }
            } finally {
                reader.dispose();
            }
        } catch (RuntimeException e) {
            throw new IOException("Background image header is invalid.", e);
        }
    }

    private static byte[] readBounded(Path path) throws IOException {
        BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        if (!attributes.isRegularFile()) {
            throw new IOException("Background cache entry is not a regular file.");
        }
        long size = attributes.size();
        if (size <= 0 || size > MAX_BYTES) {
            throw new IOException("Background cache entry has an invalid size.");
        }
        try (InputStream input = Files.newInputStream(path, StandardOpenOption.READ, LinkOption.NOFOLLOW_LINKS)) {
            byte[] data = input.readNBytes(MAX_BYTES + 1);
            if (data.length != size || data.length > MAX_BYTES) {
                throw new IOException("Background cache entry changed while reading.");
            }
            return data;
        }
    }

    private void install(Path target, byte[] bytes) throws IOException {
        Files.createDirectories(directory);
        if (!Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS)) {
            throw new IOException("Background cache directory is not a directory.");
        }
        if (!directory.equals(target.getParent())) {
            throw new IOException("Invalid background cache path.");
        }
        Path temporary = Files.createTempFile(directory, ".background-", ".tmp");
        try {
            try (FileChannel channel = FileChannel.open(temporary, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)) {
                ByteBuffer buffer = ByteBuffer.wrap(bytes);
                while (buffer.hasRemaining()) {
                    channel.write(buffer);
                }
                channel.force(true);
            }
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException e) {
            throw new IOException("Background cache cannot be updated atomically.", e);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private static String hash(byte[] bytes) {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available.", e);
        }
        return HEX.formatHex(digest.digest(bytes));
    }

    private record CachedSource(String hash, FileStamp stamp) {
    }

    private record FileStamp(long size, FileTime modified) {
    }
}
