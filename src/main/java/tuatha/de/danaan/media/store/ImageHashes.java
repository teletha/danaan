/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.store;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Collection;
import java.io.IOException;
import java.nio.file.Path;

import imagify.Imagify;

/** Perceptual hashes used to find visually similar pictures without decoding originals. */
public final class ImageHashes {

    /** Grayscale sample width and height; one bit per adjacent pixel pair gives 64 bits. */
    private static final int WIDTH = 9;
    private static final int HEIGHT = 8;

    /** Similarity threshold for perceptual-hash comparisons. */
    public static final int DEFAULT_MAX_DISTANCE = 1;

    /** Threshold used for near-duplicates during collection and folder cleanup. */
    public static final int DUPLICATE_DISTANCE = 1;

    private ImageHashes() {
    }

    /** Computes the hash of an already decoded image. */
    public static long dHash(BufferedImage image) {
        BufferedImage small = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = small.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(image, 0, 0, WIDTH, HEIGHT, null);
        } finally {
            g.dispose();
        }
        return hash(small);
    }

    /** Computes the hash of an encoded thumbnail or collected picture. */
    public static long dHash(byte[] encoded) {
        return dHash(Imagify.read(encoded).toBufferedImage());
    }

    /** Computes the hash of a file, decoding only a small scaled frame. */
    public static long dHash(Path file) throws IOException {
        return dHash(Imagify.readScaled(file, WIDTH, HEIGHT).toBufferedImage());
    }

    /** Hamming distance between two hashes; 0 means the same picture. */
    public static int distance(long first, long second) {
        return Long.bitCount(first ^ second);
    }

    /** Tests a hash against hashes collected earlier in the same batch. */
    public static boolean isNearDuplicate(long hash, Collection<Long> earlier, int maxDistance) {
        for (long previous : earlier) {
            if (distance(hash, previous) <= maxDistance) {
                return true;
            }
        }
        return false;
    }

    private static long hash(BufferedImage image) {
        int[][] gray = new int[HEIGHT][WIDTH];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int rgb = image.getRGB(Math.min(x, image.getWidth() - 1), Math.min(y, image.getHeight() - 1));
                int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
                gray[y][x] = (r * 299 + g * 587 + b * 114) / 1000;
            }
        }
        long value = 0;
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH - 1; x++) {
                if (gray[y][x] > gray[y][x + 1]) {
                    value |= 1L << (y * (WIDTH - 1) + x);
                }
            }
        }
        return value;
    }
}
