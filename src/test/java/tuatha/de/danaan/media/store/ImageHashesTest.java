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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.List;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.media.store.ImageHashes;

class ImageHashesTest {

    @Test
    void scalingTheSamePictureKeepsTheHash() {
        BufferedImage original = horizontalGradient(600, 400);
        BufferedImage scaled = scale(original, 220, 147);

        long first = ImageHashes.dHash(original);
        long second = ImageHashes.dHash(scaled);
        assertEquals(first, second);
        assertEquals(0, ImageHashes.distance(first, second));
    }

    @Test
    void differentPicturesHaveDifferentHashes() {
        long horizontal = ImageHashes.dHash(horizontalGradient(220, 160));
        BufferedImage solid = new BufferedImage(220, 160, BufferedImage.TYPE_INT_RGB);
        long other = ImageHashes.dHash(solid);
        assertTrue(ImageHashes.distance(horizontal, other) > ImageHashes.DEFAULT_MAX_DISTANCE);
    }

    @Test
    void batchDuplicateCheckComparesAgainstEarlierHashes() {
        long hash = ImageHashes.dHash(horizontalGradient(220, 160));
        long other = ImageHashes.dHash(new BufferedImage(220, 160, BufferedImage.TYPE_INT_RGB));
        assertTrue(ImageHashes.isNearDuplicate(hash, List.of(other, hash), ImageHashes.DUPLICATE_DISTANCE));
        assertFalse(ImageHashes.isNearDuplicate(hash, List.of(other), ImageHashes.DUPLICATE_DISTANCE));
        assertEquals(1, ImageHashes.DUPLICATE_DISTANCE);
    }

    private static BufferedImage scale(BufferedImage source, int width, int height) {
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.drawImage(source, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return scaled;
    }

    private static BufferedImage horizontalGradient(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int value = (x / 20 + y / 20) % 2 == 0 ? 20 : 235;
                image.setRGB(x, y, 0xFF000000 | (value << 16) | (value << 8) | value);
            }
        }
        return image;
    }
}
