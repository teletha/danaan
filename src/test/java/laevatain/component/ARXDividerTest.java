/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import static org.junit.jupiter.api.Assertions.*;
import static laevatain.preference.Theme.Key.HAIRLINE;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

class ARXDividerTest {

    @Test
    void orientationValidatesAndConfiguresSizesAndThemeAwareForeground() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXDivider horizontal = new ARXDivider();
            assertFalse(horizontal.isOpaque());
            assertEquals(new Dimension(1, 1), horizontal.getMinimumSize());
            assertEquals(new Dimension(1, 1), horizontal.getPreferredSize());
            assertEquals(new Dimension(Integer.MAX_VALUE, 1), horizontal.getMaximumSize());

            ARXDivider vertical = new ARXDivider(SwingConstants.VERTICAL);
            assertEquals(new Dimension(1, Integer.MAX_VALUE), vertical.getMaximumSize());
            assertEquals(new Dimension(1, 1), vertical.getMinimumSize());
            assertEquals(new Dimension(1, 1), vertical.getPreferredSize());

            assertThrows(IllegalArgumentException.class, () -> new ARXDivider(2));
            assertThrows(IllegalArgumentException.class, () -> new ARXDivider(-1));

            Object previous = UIManager.put(HAIRLINE, new Color(0x112233));
            try {
                ARXDivider themed = new ARXDivider();
                assertEquals(new Color(0x112233), new Color(themed.getForeground().getRGB()));
                UIManager.put(HAIRLINE, new Color(0x445566));
                assertEquals(new Color(0x445566), new Color(themed.getForeground().getRGB()));
            } finally {
                UIManager.put(HAIRLINE, previous);
            }
        });
    }

    @Test
    void paintDrawsOnePixelLineAlongTheRequestedOrientation() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXDivider horizontal = new ARXDivider(SwingConstants.HORIZONTAL);
            horizontal.setForeground(Color.RED);
            horizontal.setSize(10, 5);
            BufferedImage horizontalImage = paint(horizontal, 10, 5);
            assertEquals(10, countColor(horizontalImage, 10, 5, Color.RED));
            for (int x = 0; x < 10; x++) {
                assertEquals(Color.RED.getRGB(), horizontalImage.getRGB(x, 2));
                assertEquals(0, horizontalImage.getRGB(x, 1));
                assertEquals(0, horizontalImage.getRGB(x, 3));
            }

            ARXDivider vertical = new ARXDivider(SwingConstants.VERTICAL);
            vertical.setForeground(Color.BLUE);
            vertical.setSize(5, 10);
            BufferedImage verticalImage = paint(vertical, 5, 10);
            assertEquals(10, countColor(verticalImage, 5, 10, Color.BLUE));
            for (int y = 0; y < 10; y++) {
                assertEquals(Color.BLUE.getRGB(), verticalImage.getRGB(2, y));
                assertEquals(0, verticalImage.getRGB(1, y));
                assertEquals(0, verticalImage.getRGB(3, y));
            }

            ARXDivider empty = new ARXDivider();
            empty.setSize(0, 0);
            BufferedImage emptyImage = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
            Graphics2D graphics = emptyImage.createGraphics();
            try {
                empty.paint(graphics);
            } finally {
                graphics.dispose();
            }
            assertEquals(0, emptyImage.getRGB(0, 0));
        });
    }

    private static BufferedImage paint(ARXDivider divider, int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            divider.paint(graphics);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static int countColor(BufferedImage image, int width, int height, Color color) {
        int target = color.getRGB();
        int count = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (image.getRGB(x, y) == target) {
                    count++;
                }
            }
        }
        return count;
    }
}
