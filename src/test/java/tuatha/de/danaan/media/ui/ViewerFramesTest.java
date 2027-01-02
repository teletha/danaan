/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import javax.imageio.ImageIO;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.media.ui.ImageViewer;
import tuatha.de.danaan.media.ui.ViewerFrames;
import tuatha.de.danaan.media.ui.ImageViewer.Viewport;

class ViewerFramesTest {

    @Test
    void fitPixelsUseTheOrientedDimensionsAndTheDisplayScale() throws IOException {
        BufferedImage source = new BufferedImage(1600, 1200, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = source.createGraphics();
        try {
            g.setColor(Color.RED);
            g.fillRect(0, 0, 800, 1200);
        } finally {
            g.dispose();
        }
        ByteArrayOutputStream encoded = new ByteArrayOutputStream();
        assertTrue(ImageIO.write(source, "jpeg", encoded));
        Photo rotated = new Photo(1, 1, "", Path.of("still.jpg"), "still.jpg", "jpg", encoded.size(), 0, 1600, 1200, 0,
                null, null, null, null, null, null, null, 6, false, 0, null, 0, null, null, null, 0);

        var fit = ImageViewer.prepare(rotated, encoded.toByteArray(), new Viewport(400, 402, 1.5));

        assertEquals(1200, fit.width());
        assertEquals(1600, fit.height());
        assertEquals(385, fit.image().getWidth());
        assertEquals(513, fit.image().getHeight());
        assertTrue(new Color(fit.image().getRGB(191, 125)).getRed() > 230);
        assertTrue(new Color(fit.image().getRGB(191, 375)).getRed() < 20);
    }

    @Test
    void reversingDiscardsThePendingDisplayAndReusesItsPrefetch(@TempDir Path directory) throws Exception {
        Path path = directory.resolve("still.png");
        assertTrue(ImageIO.write(new BufferedImage(32, 32, BufferedImage.TYPE_INT_RGB), "png", path.toFile()));
        Photo still = Photo.uncatalogued(path, path);
        var displayed = new LinkedBlockingQueue<Integer>();
        var loadsAhead = new AtomicInteger();
        var prefetchNext = new AtomicBoolean();
        var aheadStarted = new CountDownLatch(1);
        var releaseAhead = new CountDownLatch(1);
        var nextStarted = new CountDownLatch(1);
        var releaseNext = new CountDownLatch(1);
        var behindStarted = new CountDownLatch(1);

        var frames = new ViewerFrames(8, index -> {
            if (index == 1) {
                loadsAhead.incrementAndGet();
                aheadStarted.countDown();
                awaitRelease(releaseAhead);
            } else if (index == 2) {
                nextStarted.countDown();
                awaitRelease(releaseNext);
            } else if (index == 6) {
                behindStarted.countDown();
            }
            return still;
        }, index -> index == 1 || (index == 2 && prefetchNext.get()) || index == 6, null, (index, loaded) -> displayed.add(index));
        try {
            SwingUtilities.invokeAndWait(() -> {
                frames.viewport(new Viewport(640, 480, 1));
                frames.request(0, 1);
            });
            assertEquals(0, displayed.poll(5, TimeUnit.SECONDS));
            assertTrue(aheadStarted.await(5, TimeUnit.SECONDS));

            SwingUtilities.invokeAndWait(() -> {
                prefetchNext.set(true);
                frames.request(1, 1);
            });
            releaseAhead.countDown();
            assertEquals(1, displayed.poll(5, TimeUnit.SECONDS));
            assertEquals(1, loadsAhead.get(), "Selecting a prefetched image must reuse the work");
            assertTrue(nextStarted.await(5, TimeUnit.SECONDS));

            SwingUtilities.invokeAndWait(() -> {
                frames.request(2, 1);
                frames.request(0, -1);
            });
            assertEquals(0, displayed.poll(5, TimeUnit.SECONDS), "The visible frame's backward neighbor must stay cached");
            releaseNext.countDown();
            assertTrue(behindStarted.await(5, TimeUnit.SECONDS));
            assertTrue(displayed.isEmpty(), "The abandoned forward request must not replace the visible image");
        } finally {
            releaseAhead.countDown();
            releaseNext.countDown();
            SwingUtilities.invokeAndWait(frames::close);
        }
    }

    private static void awaitRelease(CountDownLatch gate) throws IOException {
        try {
            if (!gate.await(5, TimeUnit.SECONDS)) {
                throw new IOException("Timed out waiting to finish the prefetch");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }
}
