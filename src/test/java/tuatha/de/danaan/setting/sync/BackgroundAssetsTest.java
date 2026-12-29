/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting.sync;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.media.store.Archives;
import tuatha.de.danaan.terminal.ui.ConsoleBackgrounds;

class BackgroundAssetsTest {

    @TempDir
    Path directory;

    @Test
    void validatesTokensAndHashes() {
        String hash = "a".repeat(64);

        assertTrue(BackgroundAssets.valid(BackgroundAssets.DEFAULT));
        assertTrue(BackgroundAssets.valid(BackgroundAssets.NONE));
        assertTrue(BackgroundAssets.valid(hash));
        assertTrue(BackgroundAssets.isImage(hash));
        assertFalse(BackgroundAssets.isImage(BackgroundAssets.DEFAULT));
        assertFalse(BackgroundAssets.isImage(BackgroundAssets.NONE));
        assertFalse(BackgroundAssets.isImage("A".repeat(64)));
        assertFalse(BackgroundAssets.isImage("g".repeat(64)));
        assertFalse(BackgroundAssets.isImage(hash.substring(1)));
        assertFalse(BackgroundAssets.valid("../" + hash));
        assertFalse(BackgroundAssets.valid(null));
        assertFalse(BackgroundAssets.isImage(null));
    }

    @Test
    void normalizesBlankDefaultAndNone() throws IOException {
        BackgroundAssets assets = new BackgroundAssets(directory.resolve("cache"));

        assertEquals(BackgroundAssets.NONE, assets.reference(null));
        assertEquals(BackgroundAssets.NONE, assets.reference("  "));
        assertEquals(BackgroundAssets.NONE, assets.reference(BackgroundAssets.NONE));
        assertEquals(BackgroundAssets.DEFAULT, assets.reference(BackgroundAssets.DEFAULT_SOURCE));
        assertEquals(BackgroundAssets.DEFAULT, assets.reference(BackgroundAssets.DEFAULT));
        assertEquals("", assets.source(BackgroundAssets.NONE));
        assertEquals("", assets.source(""));
        assertEquals(BackgroundAssets.DEFAULT_SOURCE, assets.source(BackgroundAssets.DEFAULT));
        assertFalse(assets.contains(BackgroundAssets.DEFAULT));
        assertFalse(assets.contains(BackgroundAssets.NONE));
        assertFalse(Files.exists(directory.resolve("cache")));
    }

    @Test
    void encodesUserPictureWithoutTouchingOriginal() throws IOException {
        Path picture = directory.resolve("wallpaper.png");
        ImageIO.write(picture(64, 32, false, Color.BLUE), "png", picture.toFile());
        byte[] original = Files.readAllBytes(picture);
        BackgroundAssets assets = new BackgroundAssets(directory.resolve("cache"));

        String hash = assets.reference(picture.toString());

        assertTrue(BackgroundAssets.isImage(hash));
        assertTrue(assets.contains(hash));
        assertArrayEquals(original, Files.readAllBytes(picture));
        Path cached = Path.of(assets.source(hash));
        assertTrue(Files.isRegularFile(cached));
        BufferedImage decoded = ConsoleBackgrounds.load(cached.toString());
        assertNotNull(decoded);
        assertEquals(64, decoded.getWidth());
        assertEquals(32, decoded.getHeight());
        byte[] cachedBytes = assets.bytes(hash);
        assertEquals(hash, sha256(cachedBytes));
        assertTrue(cachedBytes.length <= BackgroundAssets.MAX_BYTES);
        assertEquals(0xFF, cachedBytes[0] & 0xFF);
        assertEquals(0xD8, cachedBytes[1] & 0xFF);
    }

    @Test
    void keepsAlphaAsPngAndReducesLargePictures() throws IOException {
        Path transparent = directory.resolve("transparent.png");
        ImageIO.write(picture(32, 16, true, Color.RED), "png", transparent.toFile());
        Path large = directory.resolve("large.png");
        ImageIO.write(picture(4000, 40, false, Color.GREEN), "png", large.toFile());
        BackgroundAssets assets = new BackgroundAssets(directory.resolve("cache"));

        String alphaHash = assets.reference(transparent.toString());
        byte[] alphaBytes = assets.bytes(alphaHash);
        assertEquals(0x89, alphaBytes[0] & 0xFF);
        assertEquals('P', alphaBytes[1]);
        assertEquals('N', alphaBytes[2]);
        assertEquals('G', alphaBytes[3]);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(alphaBytes));
        assertNotNull(decoded);
        assertEquals(0, decoded.getRGB(1, 1) >>> 24);

        String largeHash = assets.reference(large.toString());
        BufferedImage reduced = ConsoleBackgrounds.load(assets.source(largeHash));
        assertNotNull(reduced);
        assertEquals(3840, reduced.getWidth());
        assertTrue(reduced.getHeight() <= 3840);
    }

    @Test
    void repeatedPollsDedupAndReuseTheCachedHash() throws IOException {
        Path picture = directory.resolve("wallpaper.png");
        ImageIO.write(picture(48, 24, false, Color.MAGENTA), "png", picture.toFile());
        BackgroundAssets assets = new BackgroundAssets(directory.resolve("cache"));

        String first = assets.reference(picture.toString());
        Path cached = Path.of(assets.source(first));
        FileTime modified = Files.getLastModifiedTime(cached);
        byte[] cachedBytes = Files.readAllBytes(cached);

        assertEquals(first, assets.reference(picture.toString()));
        assertEquals(first, assets.reference(cached.toString()));
        assertEquals(modified, Files.getLastModifiedTime(cached));
        assertArrayEquals(cachedBytes, Files.readAllBytes(cached));

        Path copy = directory.resolve("copy.png");
        Files.copy(picture, copy);
        assertEquals(first, assets.reference(copy.toString()));
        try (var files = Files.list(directory.resolve("cache"))) {
            assertEquals(1, files.filter(path -> path.getFileName().toString().endsWith(".img")).count());
        }
    }

    @Test
    void changedSourceInvalidatesTheRememberedHash() throws IOException {
        Path picture = directory.resolve("wallpaper.png");
        ImageIO.write(picture(48, 24, false, Color.BLUE), "png", picture.toFile());
        BackgroundAssets assets = new BackgroundAssets(directory.resolve("cache"));

        String first = assets.reference(picture.toString());
        ImageIO.write(picture(48, 24, false, Color.ORANGE), "png", picture.toFile());
        Files.setLastModifiedTime(picture, FileTime.fromMillis(Files.getLastModifiedTime(picture).toMillis() + 5_000));
        String second = assets.reference(picture.toString());

        assertNotEquals(first, second);
        assertTrue(assets.contains(first));
        assertTrue(assets.contains(second));
        assertEquals(second, assets.reference(picture.toString()));
    }

    @Test
    void readsPicturesInsideArchives() throws IOException {
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        ImageIO.write(picture(24, 16, false, Color.CYAN), "png", encoded);
        Path archive = directory.resolve("wallpaper.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("pictures/wallpaper.png"));
            zip.write(encoded.toByteArray());
            zip.closeEntry();
        }
        Path entry = Archives.entryPath(archive, "pictures/wallpaper.png");
        BackgroundAssets assets = new BackgroundAssets(directory.resolve("cache"));

        String hash = assets.reference(entry.toString());

        assertTrue(assets.contains(hash));
        BufferedImage decoded = ConsoleBackgrounds.load(assets.source(hash));
        assertNotNull(decoded);
        assertEquals(24, decoded.getWidth());
    }

    @Test
    void acceptsValidImagesAndReplacesInvalidCacheEntries() throws IOException {
        BackgroundAssets assets = new BackgroundAssets(directory.resolve("cache"));
        byte[] png = imageBytes(picture(40, 20, false, Color.YELLOW), "png");
        byte[] jpeg = imageBytes(picture(40, 20, false, Color.YELLOW), "jpg");
        String pngHash = sha256(png);
        String jpegHash = sha256(jpeg);

        assets.accept(pngHash, png);
        assets.accept(jpegHash, jpeg);

        assertTrue(assets.contains(pngHash));
        assertTrue(assets.contains(jpegHash));
        assertArrayEquals(png, assets.bytes(pngHash));
        assertArrayEquals(jpeg, assets.bytes(jpegHash));
        assertEquals(pngHash, assets.reference(assets.source(pngHash)));

        Path cached = Path.of(assets.source(pngHash));
        Files.writeString(cached, "corrupt");
        assertFalse(assets.contains(pngHash));
        assets.accept(pngHash, png);
        assertTrue(assets.contains(pngHash));
        assertArrayEquals(png, assets.bytes(pngHash));
    }

    @Test
    void rejectsInvalidAcceptedImagesWithoutWriting() throws IOException {
        BackgroundAssets assets = new BackgroundAssets(directory.resolve("cache"));
        byte[] png = imageBytes(picture(40, 20, false, Color.YELLOW), "png");
        String hash = sha256(png);

        assertThrows(IOException.class, () -> assets.accept("0".repeat(64), png));
        assertThrows(IOException.class, () -> assets.accept("../" + hash, png));
        assertThrows(IOException.class, () -> assets.accept(hash.toUpperCase(), png));
        assertThrows(IOException.class, () -> assets.accept(BackgroundAssets.DEFAULT, png));
        assertThrows(IOException.class, () -> assets.accept(hash, "not an image".getBytes()));

        byte[] wrongHashBytes = "not an image".getBytes();
        assertThrows(IOException.class, () -> assets.accept(sha256(wrongHashBytes), wrongHashBytes));

        byte[] oversized = imageBytes(picture(3841, 1, false, Color.YELLOW), "png");
        String oversizedHash = sha256(oversized);
        assertThrows(IOException.class, () -> assets.accept(oversizedHash, oversized));
        assertFalse(assets.contains(oversizedHash));

        byte[] truncated = Arrays.copyOf(png, png.length / 2);
        String truncatedHash = sha256(truncated);
        assertThrows(IOException.class, () -> assets.accept(truncatedHash, truncated));
        assertFalse(assets.contains(truncatedHash));

        byte[] tooLarge = new byte[BackgroundAssets.MAX_BYTES + 1];
        assertThrows(IOException.class, () -> assets.accept("a".repeat(64), tooLarge));

        assertThrows(IOException.class, () -> assets.bytes(oversizedHash));
        assertThrows(IOException.class, () -> assets.source(oversizedHash));
        assertThrows(IOException.class, () -> assets.source("invalid"));
    }

    private static BufferedImage picture(int width, int height, boolean transparent, Color color) {
        BufferedImage image = new BufferedImage(width, height, transparent ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(color);
            if (transparent) {
                graphics.fillRect(2, 2, width - 2, height - 2);
            } else {
                graphics.fillRect(0, 0, width, height);
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static byte[] imageBytes(BufferedImage image, String format) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(image, format, output));
        return output.toByteArray();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
