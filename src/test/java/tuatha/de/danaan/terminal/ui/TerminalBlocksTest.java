/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.terminal.ui.TerminalBlocks;

class TerminalBlocksTest {

    private static final Color BACKGROUND = Color.WHITE;

    private static final Color INK = Color.BLACK;

    @Test
    void fullBlocksFillAdjacentCellsAndRowsWithoutSeams() {
        int cw = 8, ch = 17;
        BufferedImage image = canvas(cw * 2, ch * 2);
        Graphics2D graphics = ink(image);
        try {
            for (int row = 0; row < 2; row++) {
                for (int col = 0; col < 2; col++) {
                    assertTrue(TerminalBlocks.paint(graphics, "█", col * cw, row * ch, cw, ch));
                }
            }
        } finally {
            graphics.dispose();
        }
        for (int y = 0; y < ch * 2; y++) {
            for (int x = 0; x < cw * 2; x++) {
                assertEquals(INK.getRGB(), image.getRGB(x, y), "background seam at " + x + "," + y);
            }
        }
    }

    @Test
    void halvesAndQuadrantsCoverExactlyTheirPartOfTheCell() {
        int cw = 8, ch = 17;
        BufferedImage upper = canvas(cw, ch);
        Graphics2D upperGraphics = ink(upper);
        try {
            assertTrue(TerminalBlocks.paint(upperGraphics, "▀", 0, 0, cw, ch));
        } finally {
            upperGraphics.dispose();
        }
        assertEquals(INK.getRGB(), upper.getRGB(0, 0));
        assertEquals(INK.getRGB(), upper.getRGB(cw - 1, ch / 2 - 1));
        assertEquals(BACKGROUND.getRGB(), upper.getRGB(0, ch / 2));

        BufferedImage lower = canvas(cw, ch);
        Graphics2D lowerGraphics = ink(lower);
        try {
            assertTrue(TerminalBlocks.paint(lowerGraphics, "▄", 0, 0, cw, ch));
        } finally {
            lowerGraphics.dispose();
        }
        assertEquals(BACKGROUND.getRGB(), lower.getRGB(0, ch / 2 - 1));
        assertEquals(INK.getRGB(), lower.getRGB(0, ch / 2));
        assertEquals(INK.getRGB(), lower.getRGB(cw - 1, ch - 1));

        BufferedImage right = canvas(cw, ch);
        Graphics2D rightGraphics = ink(right);
        try {
            assertTrue(TerminalBlocks.paint(rightGraphics, "▐", 0, 0, cw, ch));
        } finally {
            rightGraphics.dispose();
        }
        assertEquals(BACKGROUND.getRGB(), right.getRGB(cw / 2 - 1, 0));
        assertEquals(INK.getRGB(), right.getRGB(cw / 2, ch - 1));

        BufferedImage quadrant = canvas(cw, ch);
        Graphics2D quadrantGraphics = ink(quadrant);
        try {
            assertTrue(TerminalBlocks.paint(quadrantGraphics, "▘", 0, 0, cw, ch));
        } finally {
            quadrantGraphics.dispose();
        }
        assertEquals(INK.getRGB(), quadrant.getRGB(0, 0));
        assertEquals(BACKGROUND.getRGB(), quadrant.getRGB(cw / 2, 0));
        assertEquals(BACKGROUND.getRGB(), quadrant.getRGB(0, ch / 2));
    }

    @Test
    void heavyBoxLinesJoinAcrossCellBoundaries() {
        int cw = 8, ch = 17;
        BufferedImage image = canvas(cw, ch * 2);
        Graphics2D graphics = ink(image);
        try {
            assertTrue(TerminalBlocks.paint(graphics, "┃", 0, 0, cw, ch));
            assertTrue(TerminalBlocks.paint(graphics, "┃", 0, ch, cw, ch));
        } finally {
            graphics.dispose();
        }
        for (int y = 0; y < ch * 2; y++) {
            assertEquals(INK.getRGB(), image.getRGB(3, y), "gap at y=" + y);
            assertEquals(INK.getRGB(), image.getRGB(4, y), "gap at y=" + y);
        }
    }

    @Test
    void heavyHalfLineStopsAtTheCellCentre() {
        BufferedImage image = canvas(8, 17);
        Graphics2D graphics = ink(image);
        try {
            assertTrue(TerminalBlocks.paint(graphics, "╹", 0, 0, 8, 17));
        } finally {
            graphics.dispose();
        }
        assertEquals(INK.getRGB(), image.getRGB(3, 0));
        assertEquals(INK.getRGB(), image.getRGB(4, 7));
        assertEquals(BACKGROUND.getRGB(), image.getRGB(3, 8));
    }

    @Test
    void shadesUseDitherPatterns() {
        BufferedImage image = canvas(8, 8);
        Graphics2D graphics = ink(image);
        try {
            assertTrue(TerminalBlocks.paint(graphics, "▒", 0, 0, 8, 8));
        } finally {
            graphics.dispose();
        }
        assertEquals(INK.getRGB(), image.getRGB(0, 0));
        assertEquals(BACKGROUND.getRGB(), image.getRGB(1, 0));
        assertEquals(INK.getRGB(), image.getRGB(1, 1));
    }

    @Test
    void ordinaryTextIsLeftToTheFont() {
        BufferedImage image = canvas(8, 17);
        Graphics2D graphics = ink(image);
        try {
            assertFalse(TerminalBlocks.paint(graphics, "A", 0, 0, 8, 17));
        } finally {
            graphics.dispose();
        }
        assertEquals(BACKGROUND.getRGB(), image.getRGB(4, 8));
    }

    private static BufferedImage canvas(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setColor(BACKGROUND);
            graphics.fillRect(0, 0, width, height);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static Graphics2D ink(BufferedImage image) {
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(INK);
        return graphics;
    }
}
