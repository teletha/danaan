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

import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import javax.swing.JComponent;
import javax.swing.SwingUtilities;

import laevatain.preference.Theme;
import tuatha.de.danaan.mpv.Mpv;

/**
 * A lightweight component which paints libmpv video frames.
 * <p>
 * The frames come from the software render API into a native buffer, are copied into a Swing
 * {@link BufferedImage}, and are drawn like any other picture. No native child window, heavyweight
 * canvas or separate overlay window is involved, so ordinary lightweight Swing components can sit
 * on top of the video.
 * </p>
 * <p>
 * Rendering runs on its own thread because the software renderer is CPU bound and may block until
 * the next frame is due. The two image buffers are swapped so a repaint never shows a half-written
 * frame.
 * </p>
 */
final class VideoSurface extends JComponent {

    /** Upper bound for the software renderer; larger surfaces cost CPU without adding detail. */
    private static final int MAX_WIDTH = Integer.getInteger("danaan.video.maxWidth", 2560);

    private static final int MAX_HEIGHT = Integer.getInteger("danaan.video.maxHeight", 1440);

    private final Object lock = new Object();

    /** Wakes the render thread when mpv has a frame or the component changed size. */
    private final Semaphore wake = new Semaphore(0);

    private Mpv player;

    private Thread renderer;

    private Runnable firstFrame;

    private volatile boolean running;

    private Arena buffers;

    private MemorySegment buffer;

    private int width;

    private int height;

    private int stride;

    private BufferedImage front;

    private BufferedImage back;

    private int[] frontPixels;

    private int[] backPixels;

    private int requestedWidth;

    private int requestedHeight;

    private boolean resize;

    private String error;

    VideoSurface() {
        setOpaque(true);
        setBackground(Color.BLACK);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent event) {
                requestResize();
            }
        });
    }

    /**
     * Starts painting frames from an mpv instance which already has a render context.
     *
     * @param player the player; ownership passes to this surface until {@link #stop()}
     */
    void play(Mpv player) {
        play(player, null);
    }

    /** Starts the renderer and posts the first rendered frame callback to the EDT. */
    void play(Mpv player, Runnable firstFrame) {
        if (player == null) {
            throw new IllegalArgumentException("player is required");
        }
        synchronized (lock) {
            this.player = player;
            this.firstFrame = firstFrame;
            this.error = null;
            this.running = true;
        }
        player.onFrame(this::wakeUp);
        Thread thread = new Thread(this::renderLoop, "danaan-video-render");
        thread.setDaemon(true);
        synchronized (lock) {
            renderer = thread;
        }
        thread.start();
        requestResize();
    }

    /**
     * Stops the render thread. The caller must close the mpv instance afterwards; this method does
     * not, so a playback position can still be read before the player goes away.
     */
    void stop() {
        Thread thread;
        synchronized (lock) {
            running = false;
            thread = renderer;
            renderer = null;
            player = null;
            firstFrame = null;
        }
        wake.release();
        if (thread != null) {
            try {
                thread.join(1500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /**
     * Shows a message instead of frames, used when the video cannot be opened.
     *
     * @param message the message, or null to clear it
     */
    void error(String message) {
        synchronized (lock) {
            error = message;
            front = null;
        }
        repaint();
    }

    /** Releases the render buffers. The render thread must already be stopped. */
    void close() {
        stop();
        synchronized (lock) {
            if (buffers != null) {
                buffers.close();
                buffers = null;
            }
            buffer = null;
            front = null;
            back = null;
            frontPixels = null;
            backPixels = null;
            width = 0;
            height = 0;
        }
    }

    private void wakeUp() {
        wake.release();
    }

    private void requestResize() {
        int componentWidth = getWidth();
        int componentHeight = getHeight();
        if (componentWidth <= 0 || componentHeight <= 0) {
            return;
        }
        double scale = 1;
        GraphicsConfiguration configuration = getGraphicsConfiguration();
        if (configuration != null) {
            scale = configuration.getDefaultTransform().getScaleX();
        }
        int targetWidth = Math.max(1, (int) Math.round(componentWidth * scale));
        int targetHeight = Math.max(1, (int) Math.round(componentHeight * scale));
        double factor = Math.min(1, Math.min(MAX_WIDTH / (double) targetWidth, MAX_HEIGHT / (double) targetHeight));
        targetWidth = Math.max(1, (int) Math.round(targetWidth * factor));
        targetHeight = Math.max(1, (int) Math.round(targetHeight * factor));
        synchronized (lock) {
            requestedWidth = targetWidth;
            requestedHeight = targetHeight;
            resize = true;
        }
        wake.release();
    }

    private void renderLoop() {
        while (true) {
            synchronized (lock) {
                if (!running) {
                    return;
                }
            }
            try {
                if (!wake.tryAcquire(100, TimeUnit.MILLISECONDS)) {
                    continue;
                }
                // A burst of update callbacks only needs one frame.
                while (wake.tryAcquire()) {
                    // drain
                }
            } catch (InterruptedException e) {
                return;
            }
            try {
                renderOnce();
            } catch (RuntimeException e) {
                synchronized (lock) {
                    error = e.getMessage() == null ? "動画を描画できません" : e.getMessage();
                }
                SwingUtilities.invokeLater(this::repaint);
            }
        }
    }

    private void renderOnce() {
        Mpv current;
        int targetWidth;
        int targetHeight;
        int targetStride;
        MemorySegment target;
        int[] pixels;
        synchronized (lock) {
            current = player;
            if (current == null) {
                return;
            }
            if (resize) {
                allocate(requestedWidth, requestedHeight);
                resize = false;
            }
            if (front == null) {
                return;
            }
            targetWidth = width;
            targetHeight = height;
            targetStride = stride;
            target = buffer;
            pixels = backPixels;
        }
        current.renderFrame(targetWidth, targetHeight, targetStride, target);
        MemorySegment heap = MemorySegment.ofArray(pixels);
        long rowBytes = (long) targetWidth * 4;
        for (int y = 0; y < targetHeight; y++) {
            MemorySegment.copy(target, (long) y * targetStride, heap, (long) y * rowBytes, rowBytes);
        }
        Runnable rendered;
        synchronized (lock) {
            if (current != player) {
                return;
            }
            int[] swapPixels = frontPixels;
            frontPixels = backPixels;
            backPixels = swapPixels;
            BufferedImage swapImage = front;
            front = back;
            back = swapImage;
            rendered = firstFrame;
            firstFrame = null;
        }
        SwingUtilities.invokeLater(() -> {
            repaint();
            if (rendered != null) {
                rendered.run();
            }
        });
    }

    private void allocate(int targetWidth, int targetHeight) {
        // Clearing a frame (error(null) before the next video) leaves the geometry unchanged but
        // the images gone. Reallocate in that case too, or the renderer stops at the front check.
        if (targetWidth == width && targetHeight == height && buffer != null && front != null && back != null) {
            return;
        }
        if (buffers != null) {
            buffers.close();
        }
        buffers = Arena.ofShared();
        width = targetWidth;
        height = targetHeight;
        stride = ((targetWidth * 4 + 63) / 64) * 64;
        buffer = buffers.allocate((long) stride * targetHeight, 64);
        front = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        back = new BufferedImage(targetWidth, targetHeight, BufferedImage.TYPE_INT_RGB);
        frontPixels = ((DataBufferInt) front.getRaster().getDataBuffer()).getData();
        backPixels = ((DataBufferInt) back.getRaster().getDataBuffer()).getData();
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setColor(Color.BLACK);
            g.fillRect(0, 0, getWidth(), getHeight());
            synchronized (lock) {
                if (front != null) {
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    g.drawImage(front, 0, 0, getWidth(), getHeight(), null);
                    return;
                }
                if (error != null) {
                    g.setFont(Theme.font(Font.PLAIN, 13));
                    g.setColor(new Color(0xC9CDD3));
                    int textWidth = g.getFontMetrics().stringWidth(error);
                    g.drawString(error, (getWidth() - textWidth) / 2, getHeight() / 2);
                }
            }
        } finally {
            g.dispose();
        }
    }
}
