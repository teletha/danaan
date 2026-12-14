/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal.ui;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.media.store.Archives;
import tuatha.de.danaan.terminal.ui.ConsoleBackgrounds;
import tuatha.de.danaan.util.ImageTransforms;

class ConsoleBackgroundsTest {

    @Test
    void loadReadsAPhysicalPicture(@TempDir Path directory) throws IOException {
        Path file = directory.resolve("wallpaper.png");
        ImageIO.write(new BufferedImage(32, 18, BufferedImage.TYPE_INT_RGB), "png", file.toFile());

        BufferedImage loaded = ConsoleBackgrounds.load(file.toString());

        assertNotNull(loaded);
        assertEquals(32, loaded.getWidth());
        assertEquals(18, loaded.getHeight());
    }

    @Test
    void loadReadsAPictureInsideAnArchive(@TempDir Path directory) throws IOException {
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(24, 16, BufferedImage.TYPE_INT_RGB), "jpg", encoded);
        Path archive = directory.resolve("wallpaper.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("pictures/wallpaper.jpg"));
            zip.write(encoded.toByteArray());
            zip.closeEntry();
        }

        Path entry = Archives.entryPath(archive, "pictures/wallpaper.jpg");
        BufferedImage loaded = ConsoleBackgrounds.load(entry.toString());

        assertNotNull(loaded);
        assertEquals(24, loaded.getWidth());
        assertEquals(16, loaded.getHeight());
    }

    @Test
    void loadIgnoresAnEmptySource() {
        assertNull(ConsoleBackgrounds.load(""));
        assertNull(ConsoleBackgrounds.load(null));
    }

    @Test
    void loadAsyncDeliversTheReducedPictureOnTheEdt(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("wallpaper.png");
        ImageIO.write(new BufferedImage(64, 32, BufferedImage.TYPE_INT_RGB), "png", file.toFile());
        AtomicReference<BufferedImage> result = new AtomicReference<>();
        AtomicBoolean onEdt = new AtomicBoolean();
        CountDownLatch done = new CountDownLatch(1);

        ConsoleBackgrounds.loadAsync(file.toString(), 16, image -> {
            result.set(image);
            onEdt.set(SwingUtilities.isEventDispatchThread());
            done.countDown();
        });

        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertTrue(onEdt.get());
        assertNotNull(result.get());
        assertEquals(16, result.get().getWidth());
        assertEquals(8, result.get().getHeight());
    }

    @Test
    void fitPreservesAspectRatioWithinTheTile() {
        assertFit(1920, 1080, 160, 90);
        assertFit(800, 1200, 60, 90);
        assertFit(640, 640, 90, 90);
    }

    @Test
    void fitKeepsRealTransparency() {
        BufferedImage source = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = source.createGraphics();
        try {
            graphics.setColor(Color.RED);
            graphics.fillRect(0, 0, 1920, 1080);
            graphics.setComposite(AlphaComposite.Clear);
            graphics.fillRect(0, 0, 400, 300);
        } finally {
            graphics.dispose();
        }

        BufferedImage fitted = ConsoleBackgrounds.fit(source, 160, 90);

        assertTrue(fitted.getColorModel().hasAlpha());
        assertTrue(ImageTransforms.hasTransparency(fitted));
    }

    @Test
    void fitUsesTheProgressiveCatromThumbnailPipeline() {
        BufferedImage source = new BufferedImage(1920, 1080, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < source.getHeight(); y++) {
            for (int x = 0; x < source.getWidth(); x++) {
                source.setRGB(x, y, (x / 4 + y / 4) % 2 == 0 ? Color.WHITE.getRGB() : Color.BLACK.getRGB());
            }
        }

        BufferedImage fitted = ConsoleBackgrounds.fit(source, 160, 90);
        BufferedImage expected = ImageTransforms.scale(ImageTransforms.downscale(source, 320), 160, 90);

        assertEquals(expected.getWidth(), fitted.getWidth());
        assertEquals(expected.getHeight(), fitted.getHeight());
        for (int y = 0; y < fitted.getHeight(); y++) {
            for (int x = 0; x < fitted.getWidth(); x++) {
                assertEquals(expected.getRGB(x, y), fitted.getRGB(x, y), "pixel " + x + "," + y);
            }
        }
    }

    @Test
    void fitLeavesAnExactSizedSourceAlone() {
        BufferedImage source = new BufferedImage(160, 90, BufferedImage.TYPE_INT_RGB);
        assertSame(source, ConsoleBackgrounds.fit(source, 160, 90));
    }

    @Test
    void coverAnchorsTheCroppedOverflow() {
        BufferedImage wide = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < wide.getHeight(); y++) {
            for (int x = 0; x < wide.getWidth(); x++) {
                wide.setRGB(x, y, new Color(x, y, 0).getRGB());
            }
        }

        BufferedImage left = ConsoleBackgrounds.cover(wide, 160, 90, 0f, .5f);
        BufferedImage center = ConsoleBackgrounds.cover(wide, 160, 90, .5f, .5f);
        BufferedImage right = ConsoleBackgrounds.cover(wide, 160, 90, 1f, .5f);

        assertEquals(center.getRGB(0, 45), ConsoleBackgrounds.cover(wide, 160, 90).getRGB(0, 45));
        assertNotEquals(left.getRGB(0, 45), right.getRGB(0, 45));

        BufferedImage tall = new BufferedImage(100, 200, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < tall.getHeight(); y++) {
            for (int x = 0; x < tall.getWidth(); x++) {
                tall.setRGB(x, y, new Color(0, y, 0).getRGB());
            }
        }

        BufferedImage top = ConsoleBackgrounds.cover(tall, 160, 90, .5f, 0f);
        BufferedImage bottom = ConsoleBackgrounds.cover(tall, 160, 90, .5f, 1f);

        assertNotEquals(top.getRGB(80, 0), bottom.getRGB(80, 0));
    }

    @Test
    void coverKeepsTransparentPixelsTransparent() {
        BufferedImage source = new BufferedImage(200, 100, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = source.createGraphics();
        try {
            graphics.setColor(Color.RED);
            graphics.fillRect(0, 0, 100, 100);
            graphics.setComposite(AlphaComposite.Clear);
            graphics.fillRect(100, 0, 100, 100);
        } finally {
            graphics.dispose();
        }

        BufferedImage covered = ConsoleBackgrounds.cover(source, 160, 90, .5f, .5f);

        assertNotNull(covered);
        assertTrue(covered.getColorModel().hasAlpha());
        assertTrue(ImageTransforms.hasTransparency(covered));
        // The transparent half must stay transparent instead of being flattened to black.
        assertEquals(0, covered.getRGB(150, 45) >>> 24);
    }

    @Test
    void containCentersTheWholePictureAndLeavesTransparentMargins() {        BufferedImage source = new BufferedImage(200, 100, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = source.createGraphics();
        try {
            graphics.setColor(Color.RED);
            graphics.fillRect(0, 0, 200, 100);
        } finally {
            graphics.dispose();
        }

        BufferedImage contained = ConsoleBackgrounds.contain(source, 160, 90);

        assertNotNull(contained);
        assertEquals(160, contained.getWidth());
        assertEquals(90, contained.getHeight());
        assertEquals(Color.RED.getRGB(), contained.getRGB(80, 45));
        assertEquals(0, contained.getRGB(0, 0) >>> 24);
        assertEquals(0, contained.getRGB(159, 89) >>> 24);
    }

    @Test
    void overlayAlphaTracksTheConfiguredOpacity() {
        assertEquals(1f, ConsoleBackgrounds.overlayAlpha(0));
        assertEquals(0.68f, ConsoleBackgrounds.overlayAlpha(32), 0.0001f);
        assertEquals(0.25f, ConsoleBackgrounds.overlayAlpha(75), 0.0001f);
        assertEquals(0f, ConsoleBackgrounds.overlayAlpha(100));
    }

    @Test
    void overlayAlphaClipsOutOfRangeValues() {
        assertEquals(1f, ConsoleBackgrounds.overlayAlpha(-20));
        assertEquals(0f, ConsoleBackgrounds.overlayAlpha(140));
    }

    private static void assertFit(int sourceWidth, int sourceHeight, int expectedWidth, int expectedHeight) {
        BufferedImage source = new BufferedImage(sourceWidth, sourceHeight, BufferedImage.TYPE_INT_RGB);
        BufferedImage fitted = ConsoleBackgrounds.fit(source, 160, 90);
        assertNotNull(fitted);
        assertEquals(expectedWidth, fitted.getWidth());
        assertEquals(expectedHeight, fitted.getHeight());
    }
}
