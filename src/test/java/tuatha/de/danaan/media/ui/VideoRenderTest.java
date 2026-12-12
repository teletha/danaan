/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Graphics2D;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.function.BooleanSupplier;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.media.ui.VideoSurface;
import tuatha.de.danaan.media.ui.VideoViewer;
import tuatha.de.danaan.media.ui.ViewerHost;
import tuatha.de.danaan.media.ui.ViewerListener;
import tuatha.de.danaan.mpv.Mpv;
import tuatha.de.danaan.mpv.MpvNative;

/**
 * Checks the software render path which keeps the video viewer lightweight. The tests need a real
 * video file, so they only run when {@code -Ddanaan.mpv.sample=<path to a local mp4>} is given.
 */
class VideoRenderTest {

    private static final int WIDTH = 640;

    private static final int HEIGHT = 360;

    private static final int STRIDE = ((WIDTH * 4 + 63) / 64) * 64;

    @Test
    void drawsFramesIntoCallerMemory() throws Exception {
        Path video = sample();
        try (Mpv player = Mpv.openRender(Map.of("audio", "no", "pause", "yes"));
                Arena arena = Arena.ofConfined()) {
            player.load(video);
            player.command("seek", "1.0", "absolute+exact");
            MemorySegment buffer = arena.allocate((long) STRIDE * HEIGHT, 64);
            assertTrue(awaitFrame(player, buffer), "The software renderer produced a black frame");
        }
    }

    @Test
    void paintsRenderedFramesInALightweightComponent() throws Exception {
        Path video = sample();
        VideoSurface surface = new VideoSurface();
        Mpv player = Mpv.openRender(Map.of("audio", "no", "pause", "yes"));
        try {
            SwingUtilities.invokeAndWait(() -> surface.setSize(WIDTH, HEIGHT));
            player.load(video);
            player.command("seek", "1.0", "absolute+exact");
            surface.play(player);
            assertTrue(awaitPainted(surface), "The surface never painted a video frame");
        } finally {
            surface.stop();
            player.close();
            surface.close();
        }
    }

    @Test
    void paintsAgainAfterNavigatingToAnotherVideo() throws Exception {
        Path video = sample();
        VideoSurface surface = new VideoSurface();
        Mpv player = Mpv.openRender(Map.of("audio", "no", "pause", "yes"));
        try {
            SwingUtilities.invokeAndWait(() -> surface.setSize(WIDTH, HEIGHT));
            player.load(video);
            player.command("seek", "1.0", "absolute+exact");
            surface.play(player);
            assertTrue(awaitPainted(surface), "The first video never painted a frame");

            // Navigation clears the previous picture while the component keeps its size.
            surface.stop();
            SwingUtilities.invokeAndWait(() -> surface.error(null));
            surface.play(player);
            assertTrue(awaitPainted(surface), "The next video was silent but never painted a frame");
        } finally {
            surface.stop();
            player.close();
            surface.close();
        }
    }

    @Test
    void canSeekAndReplayAfterPlaybackEnds() throws Exception {
        Path video = sample();
        var create = new FutureTask<>(() -> new VideoViewer(new PlaybackHost()));
        SwingUtilities.invokeAndWait(create);
        VideoViewer viewer = create.get();
        try {
            SwingUtilities.invokeAndWait(() -> {
                viewer.component().setSize(WIDTH, HEIGHT);
                viewer.show(Photo.uncataloguedVideo(video), 1);
            });
            assertTrue(await(viewer::ready), "The viewer never opened the clip");
            Field playerField = VideoViewer.class.getDeclaredField("player");
            playerField.setAccessible(true);
            Mpv player = (Mpv) playerField.get(viewer);
            double duration = position(player, "duration");

            SwingUtilities.invokeAndWait(() -> player.command("seek", Double.toString(Math.max(0, duration - 0.25)),
                    "absolute+exact"));
            assertTrue(await(() -> "yes".equals(player.property("eof-reached")) && viewer.paused()),
                    "The player should keep the finished clip open and pause");
            SwingUtilities.invokeAndWait(viewer::togglePlayback);
            assertTrue(await(() -> !viewer.paused() && position(player, "time-pos") > 0
                    && position(player, "time-pos") < duration / 2), "Play should start the finished clip again");

            SwingUtilities.invokeAndWait(() -> viewer.seekToPercent(100));
            assertTrue(await(() -> "yes".equals(player.property("eof-reached")) && viewer.paused()));
            SwingUtilities.invokeAndWait(() -> {
                BorderLayout layout = (BorderLayout) viewer.controls().getLayout();
                Component bar = layout.getLayoutComponent(BorderLayout.NORTH);
                bar.setSize(WIDTH, 170);
                bar.dispatchEvent(new MouseEvent(bar, MouseEvent.MOUSE_PRESSED, 0, 0, WIDTH / 2, 150, 1, false,
                        MouseEvent.BUTTON1));
                bar.dispatchEvent(new MouseEvent(bar, MouseEvent.MOUSE_RELEASED, 0, 0, WIDTH / 2, 150, 1, false,
                        MouseEvent.BUTTON1));
            });
            assertTrue(await(() -> viewer.paused() && Math.abs(position(player, "time-pos") - duration / 2) < 0.15),
                    "The seek bar should move away from the end while paused");
            SwingUtilities.invokeAndWait(viewer::togglePlayback);
            assertTrue(await(() -> !viewer.paused() && position(player, "time-pos") > duration / 2 + 0.15),
                    "Play should resume from the selected position");
        } finally {
            SwingUtilities.invokeAndWait(viewer::close);
        }
    }

    private static double position(Mpv player, String property) {
        String value = player.property(property);
        return value == null ? -1 : Double.parseDouble(value);
    }

    private static boolean await(BooleanSupplier predicate) throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline) {
            if (predicate.getAsBoolean()) {
                return true;
            }
            Thread.sleep(20);
        }
        return false;
    }

    private static final class PlaybackHost implements ViewerHost {

        @Override
        public void move(int delta) {
        }

        @Override
        public void toast(String text) {
        }

        @Override
        public void showOverlay() {
        }

        @Override
        public void hoveringControls(boolean hovering) {
        }

        @Override
        public void ready() {
        }

        @Override
        public void switchDisplay() {
        }

        @Override
        public ViewerListener listener() {
            return (photo, favorite) -> {
            };
        }
    }

    /** Pumps frames until one is not black, which means libmpv really decoded the video. */
    private static boolean awaitFrame(Mpv player, MemorySegment buffer) throws InterruptedException {
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline) {
            player.renderFrame(WIDTH, HEIGHT, STRIDE, buffer);
            if (brightness(buffer) > 1000) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    /** Paints the component into an image until the video shows through. */
    private static boolean awaitPainted(VideoSurface surface) throws Exception {
        BufferedImage image = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        long deadline = System.nanoTime() + 5_000_000_000L;
        while (System.nanoTime() < deadline) {
            SwingUtilities.invokeAndWait(() -> {
                Graphics2D g = image.createGraphics();
                try {
                    surface.paint(g);
                } finally {
                    g.dispose();
                }
            });
            long bright = 0;
            for (int y = 0; y < HEIGHT; y += 4) {
                for (int x = 0; x < WIDTH; x += 4) {
                    bright += (image.getRGB(x, y) >> 16) & 0xFF;
                }
            }
            if (bright > 1000) {
                return true;
            }
            Thread.sleep(50);
        }
        return false;
    }

    /** Sums the red channel of a bgr0 buffer. */
    private static long brightness(MemorySegment buffer) {
        long total = 0;
        for (int y = 0; y < HEIGHT; y += 4) {
            for (int x = 0; x < WIDTH; x += 4) {
                total += buffer.get(ValueLayout.JAVA_BYTE, (long) y * STRIDE + (long) x * 4 + 2) & 0xFF;
            }
        }
        return total;
    }

    private static Path sample() {
        String sample = System.getProperty("danaan.mpv.sample");
        assumeTrue(sample != null && !sample.isBlank(), "Set -Ddanaan.mpv.sample=<path to a local mp4>");
        assumeTrue(MpvNative.isAvailable(), "libmpv is not available on this machine");
        Path video = Path.of(sample);
        assumeTrue(Files.isRegularFile(video), "Sample video does not exist: " + sample);
        return video;
    }
}
