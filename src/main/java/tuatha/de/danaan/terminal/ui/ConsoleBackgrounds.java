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

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOError;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import imagify.Imagify;
import tuatha.de.danaan.media.store.Archives;
import tuatha.de.danaan.util.ImageTransforms;

/** Loads and scales the picture shown behind the terminal text. */
public final class ConsoleBackgrounds {

    /** One decode request, so the light and dark settings can share the same picture. */
    private record Request(String source, int maxEdge) {
    }

    /** Decoding a wallpaper is memory hungry, so one background thread does them in turn. */
    private static final ExecutorService LOADER = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "danaan-console-background");
        thread.setDaemon(true);
        return thread;
    });

    /** Decodes which have not reached their callbacks yet, keyed by the work they perform. */
    private static final Map<Request, CompletableFuture<BufferedImage>> PENDING = new ConcurrentHashMap<>();

    private ConsoleBackgrounds() {
    }

    /**
     * Reads the picture from the classpath first, so a bundled default still works from a packaged
     * install, then from the filesystem for a user chosen picture. A synthetic path below a
     * supported archive resolves through the archive reader, so a grid photo can be used directly.
     *
     * @param source a classpath resource name, a file path or an archive entry path, possibly empty
     * @return the decoded picture, or null when the source is empty or unreadable
     */
    public static BufferedImage load(String source) {
        if (source == null || source.isBlank()) {
            return null;
        }
        try (InputStream stream = open(source)) {
            if (stream != null) {
                // Imagify detects the format from the header, so a picture picked in the library
                // keeps working for WebP and AVIF, which ImageIO does not decode on its own.
                return Imagify.read(stream).toBufferedImage();
            }
        } catch (IOException | RuntimeException | IOError | LinkageError error) {
            return null;
        }
        // A library photo inside an archive is addressed by a synthetic path which only the
        // archive reader can resolve, and only while the catalogue still holds the entry.
        try {
            return Imagify.read(Archives.read(Path.of(source))).toBufferedImage();
        } catch (IOException | RuntimeException | IOError | LinkageError error) {
            return null;
        }
    }

    private static InputStream open(String source) {
        InputStream resource = ConsoleBackgrounds.class.getClassLoader().getResourceAsStream(source);
        if (resource != null) {
            return resource;
        }
        try {
            Path path = Path.of(source);
            return Files.exists(path) ? Files.newInputStream(path) : null;
        } catch (IOException | RuntimeException error) {
            return null;
        }
    }

    /**
     * Loads a picture without blocking the event dispatch thread and delivers it there.
     * <p>
     * A camera image can take seconds to decode and needs several hundred megabytes at full
     * resolution. The decode and the first reduction both run on a background thread, and the
     * result is reduced to {@code maxEdge} before it reaches the UI. Requests for the same source
     * and size share one decode, so the light and dark previews do not read a picture twice.
     * </p>
     *
     * @param source a classpath resource name, a file path or an archive entry path
     * @param maxEdge the longest edge of the delivered picture, or 0 to keep the decoded size
     * @param whenReady receives the picture, or null when the source cannot be read, on the EDT
     */
    public static void loadAsync(String source, int maxEdge, Consumer<BufferedImage> whenReady) {
        if (source == null || source.isBlank()) {
            SwingUtilities.invokeLater(() -> whenReady.accept(null));
            return;
        }
        Request request = new Request(source, maxEdge);
        CompletableFuture<BufferedImage> pending = PENDING
                .computeIfAbsent(request, key -> CompletableFuture.supplyAsync(() -> reduced(load(source), maxEdge), LOADER));
        pending.whenComplete((image, error) -> {
            PENDING.remove(request, pending);
            SwingUtilities.invokeLater(() -> whenReady.accept(error == null ? image : null));
        });
    }

    /** Reduces a decoded picture before it is kept by a UI component. */
    private static BufferedImage reduced(BufferedImage image, int maxEdge) {
        if (image == null || maxEdge <= 0) {
            return image;
        }
        return ImageTransforms.scale(ImageTransforms.downscale(image, maxEdge * 2), maxEdge);
    }

    /** Scales the picture to cover the target, centring the cropped overflow. */
    public static BufferedImage cover(BufferedImage image, int width, int height) {
        return cover(image, width, height, .5f, .5f);
    }

    /**
     * Scales the picture to cover the target and anchors the cropped overflow.
     *
     * @param xAnchor 0 keeps the left edge, 0.5 centres and 1 keeps the right edge
     * @param yAnchor 0 keeps the top edge, 0.5 centres and 1 keeps the bottom edge
     */
    public static BufferedImage cover(BufferedImage image, int width, int height, float xAnchor, float yAnchor) {
        int imageWidth = image.getWidth(), imageHeight = image.getHeight();
        if (imageWidth <= 0 || imageHeight <= 0 || width <= 0 || height <= 0) {
            return null;
        }
        double scale = Math.max(width / (double) imageWidth, height / (double) imageHeight);
        int drawWidth = (int) Math.ceil(imageWidth * scale), drawHeight = (int) Math.ceil(imageHeight * scale);
        int x = Math.round((width - drawWidth) * Math.clamp(xAnchor, 0f, 1f));
        int y = Math.round((height - drawHeight) * Math.clamp(yAnchor, 0f, 1f));
        return scaled(image, width, height, drawWidth, drawHeight, x, y, BufferedImage.TYPE_INT_RGB);
    }

    /**
     * Scales the picture to fit inside the target, centering it without distorting it.
     * <p>
     * The margins stay transparent so the caller can paint the terminal background below the
     * picture, exactly where the glyph cells are not covered by it.
     * </p>
     */
    public static BufferedImage contain(BufferedImage image, int width, int height) {
        int imageWidth = image.getWidth(), imageHeight = image.getHeight();
        if (imageWidth <= 0 || imageHeight <= 0 || width <= 0 || height <= 0) {
            return null;
        }
        double scale = Math.min(width / (double) imageWidth, height / (double) imageHeight);
        int drawWidth = Math.max(1, (int) Math.round(imageWidth * scale));
        int drawHeight = Math.max(1, (int) Math.round(imageHeight * scale));
        int x = (width - drawWidth) / 2, y = (height - drawHeight) / 2;
        return scaled(image, width, height, drawWidth, drawHeight, x, y, BufferedImage.TYPE_INT_ARGB);
    }

    /**
     * Scales the picture down to fit inside the target while preserving its aspect ratio.
     * <p>
     * One bilinear pass from a full size wallpaper to a small preview tile leaves moiré on fine
     * detail. The source is halved first and the last step uses Catmull-Rom, the same pipeline the
     * library uses for its thumbnails.
     * </p>
     */
    public static BufferedImage fit(BufferedImage image, int width, int height) {
        int imageWidth = image.getWidth(), imageHeight = image.getHeight();
        if (imageWidth <= 0 || imageHeight <= 0 || width <= 0 || height <= 0) {
            return null;
        }
        double scale = Math.min(width / (double) imageWidth, height / (double) imageHeight);
        int drawWidth = Math.max(1, (int) Math.round(imageWidth * scale));
        int drawHeight = Math.max(1, (int) Math.round(imageHeight * scale));
        BufferedImage reduced = ImageTransforms.downscale(image, Math.max(drawWidth, drawHeight) * 2);
        return ImageTransforms.scale(reduced, drawWidth, drawHeight);
    }

    /**
     * Converts the picture's opacity to the alpha of the cell backgrounds drawn over it, so the
     * terminal text keeps its contrast while the picture still shows through.
     *
     * @param opacity the picture opacity in percent, clipped to 0..100
     * @return the overlay alpha: 1 hides the picture, 0 leaves it fully visible
     */
    public static float overlayAlpha(int opacity) {
        return 1f - Math.clamp(opacity, 0, 100) / 100f;
    }

    private static BufferedImage scaled(BufferedImage image, int width, int height, int drawWidth, int drawHeight,
            int x, int y, int type) {
        BufferedImage scaled = new BufferedImage(width, height, type);
        Graphics2D g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, x, y, drawWidth, drawHeight, null);
        } finally {
            g.dispose();
        }
        return scaled;
    }
}
