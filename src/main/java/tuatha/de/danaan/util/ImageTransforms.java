/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.util;

import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;

import imagify.BufferedImageResize;
import imagify.ResizeAlgorithm;

/**
 * Pixel operations shared by thumbnail generation and the full screen viewer.
 */
public final class ImageTransforms {

    private ImageTransforms() {
    }

    /**
     * Applies an EXIF orientation to an image.
     * <p>
     * The mapping is the one described by the EXIF specification. Orientations outside the known
     * range leave the image untouched.
     * </p>
     *
     * @param source the decoded image
     * @param orientation the EXIF orientation, from 1 to 8
     * @return a correctly oriented image, or the source itself when no rotation is needed
     */
    public static BufferedImage orient(BufferedImage source, int orientation) {
        return switch (orientation) {
        case 2 -> flipHorizontal(source);
        case 3 -> rotate(source, 180);
        case 4 -> flipVertical(source);
        case 5 -> flipHorizontal(rotate(source, 90));
        case 6 -> rotate(source, 90);
        case 7 -> flipHorizontal(rotate(source, 270));
        case 8 -> rotate(source, 270);
        default -> source;
        };
    }

    /**
     * Rotates an image clockwise.
     *
     * @param source the source image
     * @param degrees 90, 180 or 270
     * @return the rotated image
     */
    public static BufferedImage rotate(BufferedImage source, int degrees) {
        int normalized = ((degrees % 360) + 360) % 360;
        if (normalized == 0) {
            return source;
        }
        boolean quarter = normalized == 90 || normalized == 270;
        int width = quarter ? source.getHeight() : source.getWidth();
        int height = quarter ? source.getWidth() : source.getHeight();
        BufferedImage target = new BufferedImage(width, height, withAlpha(source, BufferedImage.TYPE_INT_ARGB));
        Graphics2D graphics = target.createGraphics();
        try {
            switch (normalized) {
            case 90 -> {
                graphics.translate(width, 0);
                graphics.rotate(Math.PI / 2);
            }
            case 180 -> {
                graphics.translate(width, height);
                graphics.rotate(Math.PI);
            }
            default -> {
                graphics.translate(0, height);
                graphics.rotate(-Math.PI / 2);
            }
            }
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    /**
     * Mirrors an image left to right.
     *
     * @param source the source image
     * @return the mirrored image
     */
    public static BufferedImage flipHorizontal(BufferedImage source) {
        BufferedImage target = new BufferedImage(source.getWidth(), source.getHeight(), withAlpha(source, BufferedImage.TYPE_INT_ARGB));
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.translate(source.getWidth(), 0);
            graphics.scale(-1, 1);
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    /**
     * Mirrors an image top to bottom.
     *
     * @param source the source image
     * @return the mirrored image
     */
    public static BufferedImage flipVertical(BufferedImage source) {
        BufferedImage target = new BufferedImage(source.getWidth(), source.getHeight(), withAlpha(source, BufferedImage.TYPE_INT_ARGB));
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.translate(0, source.getHeight());
            graphics.scale(1, -1);
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    /**
     * Scales an image down while keeping its alpha channel intact.
     * <p>
     * The resampling is done by imagify's Catmull-Rom filter. Catmull-Rom is sharper than Java2D's
     * default bicubic interpolation and is the algorithm imagify uses as its own default.
     * </p>
     *
     * @param source the source image
     * @param maxSize the maximum length of either edge
     * @return the scaled image
     */
    public static BufferedImage scale(BufferedImage source, int maxSize) {
        int sourceWidth = source.getWidth();
        int sourceHeight = source.getHeight();
        int width = sourceWidth;
        int height = sourceHeight;
        if (maxSize > 0 && (sourceWidth > maxSize || sourceHeight > maxSize)) {
            double scale = (double) maxSize / Math.max(sourceWidth, sourceHeight);
            width = Math.max(1, (int) Math.round(sourceWidth * scale));
            height = Math.max(1, (int) Math.round(sourceHeight * scale));
        }
        return scale(source, width, height);
    }

    /**
     * Scales an image to exactly the requested size with Catmull-Rom resampling.
     * <p>
     * {@link #scale(BufferedImage, int)} derives the second edge from the aspect ratio. Callers
     * which have already rounded both edges - for example a thumbnail that must fit a fixed tile -
     * use this overload so the result is exactly the requested size.
     * </p>
     *
     * @param source the source image
     * @param width the target width
     * @param height the target height
     * @return the scaled image, or the source when it already has the requested size
     */
    public static BufferedImage scale(BufferedImage source, int width, int height) {
        if (width <= 0 || height <= 0) {
            throw new IllegalArgumentException("Invalid target size: " + width + "x" + height);
        }
        if (source.getWidth() == width && source.getHeight() == height) {
            return source;
        }
        return BufferedImageResize.resize(width, height, ResizeAlgorithm.CATROM).apply(source);
    }

    /**
     * Reduces an image to at most {@code maxSize} pixels on the longest edge with a cheap,
     * progressive Java2D pass.
     * <p>
     * This is intended as a pre-pass before a high quality resampler. Running CATROM directly on a
     * 12 MP photo allocates several large full-resolution arrays, while halving the image a few
     * times first leaves only a few hundred pixels for the final filter. The aspect ratio and any
     * real transparency are preserved.
     * </p>
     *
     * @param source the decoded image
     * @param maxSize the longest edge after this pass
     * @return the reduced image, or the source when it is already small enough
     */
    public static BufferedImage downscale(BufferedImage source, int maxSize) {
        int width = source.getWidth();
        int height = source.getHeight();
        if (maxSize <= 0 || (width <= maxSize && height <= maxSize)) {
            return source;
        }
        int type = source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
        BufferedImage current = source;
        while (Math.max(width, height) > maxSize) {
            int longest = Math.max(width, height);
            int target = Math.max(maxSize, (longest + 1) / 2);
            int nextWidth = Math.max(1, (int) Math.round(width * (double) target / longest));
            int nextHeight = Math.max(1, (int) Math.round(height * (double) target / longest));
            BufferedImage next = new BufferedImage(nextWidth, nextHeight, type);
            Graphics2D graphics = next.createGraphics();
            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_SPEED);
                graphics.drawImage(current, 0, 0, nextWidth, nextHeight, null);
            } finally {
                graphics.dispose();
            }
            current = next;
            width = nextWidth;
            height = nextHeight;
        }
        return current;
    }

    /**
     * Tests whether an image contains at least one pixel which is not fully opaque.
     * <p>
     * Decoders frequently return an ARGB image for an opaque source, so the presence of an alpha
     * channel alone is not enough.
     * </p>
     *
     * @param image the image
     * @return true when the alpha channel actually carries transparency
     */
    public static boolean hasTransparency(BufferedImage image) {
        if (!image.getColorModel().hasAlpha()) {
            return false;
        }
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) >>> 24) != 0xFF) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * Converts an image to an opaque RGB one with a straight blit.
     * <p>
     * Decoders such as jpegli always return an image whose alpha channel is fully opaque. For those
     * images {@link #flatten(BufferedImage, int, Color)} only pays for bicubic interpolation and
     * anti-aliasing setup that cannot change a single pixel. A source copy with {@link AlphaComposite#Src}
     * is the same blit without those hints. {@link #hasTransparency(BufferedImage)} does not have to
     * be called first when the caller already knows the pixels are opaque.
     * </p>
     *
     * @param source an image whose pixels are all opaque
     * @return an opaque RGB image
     */
    public static BufferedImage toOpaque(BufferedImage source) {
        BufferedImage target = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Src);
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    /**
     * Flattens an image onto an opaque background and optionally scales it down.
     *
     * @param source the source image
     * @param maxSize the maximum length of either edge, or 0 to keep the original size
     * @param background the colour behind transparent pixels
     * @return an opaque RGB image
     */
    public static BufferedImage flatten(BufferedImage source, int maxSize, Color background) {
        int width = source.getWidth();
        int height = source.getHeight();
        if (maxSize > 0 && (width > maxSize || height > maxSize)) {
            double scale = (double) maxSize / Math.max(width, height);
            width = Math.max(1, (int) Math.round(width * scale));
            height = Math.max(1, (int) Math.round(height * scale));
        }
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = target.createGraphics();
        try {
            graphics.setColor(background);
            graphics.fillRect(0, 0, width, height);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return target;
    }

    private static int withAlpha(BufferedImage source, int opaque) {
        return source.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : opaque;
    }
}
