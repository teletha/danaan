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

import java.awt.Graphics2D;

/**
 * Paints the Unicode block elements and box drawing characters as exact cell geometry. A font's
 * glyph for these characters usually leaves a hairline of the cell background at the edge, which
 * turns pixel-art logos into stripes and borders into dashed lines.
 */
final class TerminalBlocks {

    private TerminalBlocks() {
    }

    /**
     * Fills the given cell with the shape of a block or box drawing character.
     *
     * @param text one grapheme which may be such a character
     * @return true when the text was drawn and the cell is complete
     */
    static boolean paint(Graphics2D graphics, String text, int x, int y, int width, int height) {
        if (text.length() != 1) {
            return false;
        }
        char glyph = text.charAt(0);
        if (glyph >= 0x2500 && glyph <= 0x257F) {
            return paintBox(graphics, glyph, x, y, width, height);
        }
        int halfWidth = width / 2, halfHeight = height / 2;
        int otherWidth = width - halfWidth, otherHeight = height - halfHeight;
        switch (glyph) {
        case 0x2580 -> graphics.fillRect(x, y, width, halfHeight); // upper half
        case 0x2584 -> graphics.fillRect(x, y + halfHeight, width, otherHeight); // lower half
        case 0x2588 -> graphics.fillRect(x, y, width, height); // full block
        case 0x258C -> graphics.fillRect(x, y, halfWidth, height); // left half
        case 0x2590 -> graphics.fillRect(x + halfWidth, y, otherWidth, height); // right half
        case 0x2581, 0x2582, 0x2583, 0x2585, 0x2586, 0x2587 -> {
            int ink = fraction(height, glyph - 0x2580);
            graphics.fillRect(x, y + height - ink, width, ink);
        }
        case 0x2589, 0x258A, 0x258B, 0x258D, 0x258E, 0x258F -> graphics.fillRect(x, y,
                fraction(width, glyph - 0x2588), height);
        case 0x2594 -> graphics.fillRect(x, y, width, fraction(height, 1));
        case 0x2595 -> {
            int ink = fraction(width, 1);
            graphics.fillRect(x + width - ink, y, ink, height);
        }
        case 0x2591 -> shade(graphics, x, y, width, height, 1);
        case 0x2592 -> shade(graphics, x, y, width, height, 2);
        case 0x2593 -> shade(graphics, x, y, width, height, 3);
        case 0x2596 -> graphics.fillRect(x, y + halfHeight, halfWidth, otherHeight);
        case 0x2597 -> graphics.fillRect(x + halfWidth, y + halfHeight, otherWidth, otherHeight);
        case 0x2598 -> graphics.fillRect(x, y, halfWidth, halfHeight);
        case 0x2599 -> {
            graphics.fillRect(x, y, halfWidth, height);
            graphics.fillRect(x + halfWidth, y + halfHeight, otherWidth, otherHeight);
        }
        case 0x259A -> {
            graphics.fillRect(x, y, halfWidth, halfHeight);
            graphics.fillRect(x + halfWidth, y + halfHeight, otherWidth, otherHeight);
        }
        case 0x259B -> {
            graphics.fillRect(x, y, width, halfHeight);
            graphics.fillRect(x, y + halfHeight, halfWidth, otherHeight);
        }
        case 0x259C -> {
            graphics.fillRect(x, y, width, halfHeight);
            graphics.fillRect(x + halfWidth, y + halfHeight, otherWidth, otherHeight);
        }
        case 0x259D -> graphics.fillRect(x + halfWidth, y, otherWidth, halfHeight);
        case 0x259E -> {
            graphics.fillRect(x + halfWidth, y, otherWidth, halfHeight);
            graphics.fillRect(x, y + halfHeight, halfWidth, otherHeight);
        }
        case 0x259F -> {
            graphics.fillRect(x + halfWidth, y, otherWidth, height);
            graphics.fillRect(x, y + halfHeight, halfWidth, otherHeight);
        }
        default -> {
            return false;
        }
        }
        return true;
    }

    /**
     * Draws a box drawing character. The four arms of the junction are encoded as 0 (none), 1
     * (light), 2 (heavy) or 3 (double), which is exactly how the Unicode names describe them.
     */
    private static boolean paintBox(Graphics2D graphics, char glyph, int x, int y, int width, int height) {
        int light = 1, heavy = 2;
        switch (glyph) {
        // Straight lines, including the dashed variants which are drawn solid.
        case 0x2500, 0x2504, 0x2508, 0x254C -> arms(graphics, x, y, width, height, light, 0, 1, 0, 1);
        case 0x2501, 0x2505, 0x2509, 0x254D -> arms(graphics, x, y, width, height, light, 0, 2, 0, 2);
        case 0x2502, 0x2506, 0x250A, 0x254E -> arms(graphics, x, y, width, height, light, 1, 0, 1, 0);
        case 0x2503, 0x2507, 0x250B, 0x254F -> arms(graphics, x, y, width, height, light, 2, 0, 2, 0);
        // Light and heavy corners.
        case 0x250C -> arms(graphics, x, y, width, height, light, 0, 1, 1, 0);
        case 0x250D -> arms(graphics, x, y, width, height, light, 0, 2, 1, 0);
        case 0x250E -> arms(graphics, x, y, width, height, light, 0, 1, 2, 0);
        case 0x250F -> arms(graphics, x, y, width, height, light, 0, 2, 2, 0);
        case 0x2510 -> arms(graphics, x, y, width, height, light, 0, 0, 1, 1);
        case 0x2511 -> arms(graphics, x, y, width, height, light, 0, 0, 1, 2);
        case 0x2512 -> arms(graphics, x, y, width, height, light, 0, 0, 2, 1);
        case 0x2513 -> arms(graphics, x, y, width, height, light, 0, 0, 2, 2);
        case 0x2514 -> arms(graphics, x, y, width, height, light, 1, 1, 0, 0);
        case 0x2515 -> arms(graphics, x, y, width, height, light, 1, 2, 0, 0);
        case 0x2516 -> arms(graphics, x, y, width, height, light, 2, 1, 0, 0);
        case 0x2517 -> arms(graphics, x, y, width, height, light, 2, 2, 0, 0);
        case 0x2518 -> arms(graphics, x, y, width, height, light, 1, 0, 0, 1);
        case 0x2519 -> arms(graphics, x, y, width, height, light, 1, 0, 0, 2);
        case 0x251A -> arms(graphics, x, y, width, height, light, 2, 0, 0, 1);
        case 0x251B -> arms(graphics, x, y, width, height, light, 2, 0, 0, 2);
        // Light and heavy tees and crosses.
        case 0x251C -> arms(graphics, x, y, width, height, light, 1, 1, 1, 0);
        case 0x2523 -> arms(graphics, x, y, width, height, light, 2, 2, 2, 0);
        case 0x2524 -> arms(graphics, x, y, width, height, light, 1, 0, 1, 1);
        case 0x252B -> arms(graphics, x, y, width, height, light, 2, 0, 2, 2);
        case 0x252C -> arms(graphics, x, y, width, height, light, 0, 1, 1, 1);
        case 0x2533 -> arms(graphics, x, y, width, height, light, 0, 2, 2, 2);
        case 0x2534 -> arms(graphics, x, y, width, height, light, 1, 1, 0, 1);
        case 0x253B -> arms(graphics, x, y, width, height, light, 2, 2, 0, 2);
        case 0x253C -> arms(graphics, x, y, width, height, light, 1, 1, 1, 1);
        case 0x254B -> arms(graphics, x, y, width, height, light, 2, 2, 2, 2);
        // Double lines.
        case 0x2550 -> arms(graphics, x, y, width, height, light, 0, 3, 0, 3);
        case 0x2551 -> arms(graphics, x, y, width, height, light, 3, 0, 3, 0);
        case 0x2554 -> arms(graphics, x, y, width, height, light, 0, 3, 3, 0);
        case 0x2557 -> arms(graphics, x, y, width, height, light, 0, 0, 3, 3);
        case 0x255A -> arms(graphics, x, y, width, height, light, 3, 3, 0, 0);
        case 0x255D -> arms(graphics, x, y, width, height, light, 3, 0, 0, 3);
        case 0x2560 -> arms(graphics, x, y, width, height, light, 3, 3, 3, 0);
        case 0x2563 -> arms(graphics, x, y, width, height, light, 3, 0, 3, 3);
        case 0x2566 -> arms(graphics, x, y, width, height, light, 0, 3, 3, 3);
        case 0x2569 -> arms(graphics, x, y, width, height, light, 3, 3, 0, 3);
        case 0x256C -> arms(graphics, x, y, width, height, light, 3, 3, 3, 3);
        // Corners which mix a single and a double line.
        case 0x2552 -> arms(graphics, x, y, width, height, light, 0, 3, 1, 0);
        case 0x2553 -> arms(graphics, x, y, width, height, light, 0, 1, 3, 0);
        case 0x2555 -> arms(graphics, x, y, width, height, light, 0, 0, 1, 3);
        case 0x2556 -> arms(graphics, x, y, width, height, light, 0, 0, 3, 1);
        case 0x2558 -> arms(graphics, x, y, width, height, light, 1, 3, 0, 0);
        case 0x2559 -> arms(graphics, x, y, width, height, light, 3, 1, 0, 0);
        case 0x255B -> arms(graphics, x, y, width, height, light, 1, 0, 0, 3);
        case 0x255C -> arms(graphics, x, y, width, height, light, 3, 0, 0, 1);
        // Tees which mix a single and a double line.
        case 0x255E -> arms(graphics, x, y, width, height, light, 1, 3, 1, 0);
        case 0x255F -> arms(graphics, x, y, width, height, light, 3, 1, 3, 0);
        case 0x2561 -> arms(graphics, x, y, width, height, light, 1, 0, 1, 3);
        case 0x2562 -> arms(graphics, x, y, width, height, light, 3, 0, 3, 1);
        case 0x2564 -> arms(graphics, x, y, width, height, light, 0, 3, 1, 3);
        case 0x2565 -> arms(graphics, x, y, width, height, light, 0, 1, 3, 1);
        case 0x2567 -> arms(graphics, x, y, width, height, light, 1, 3, 0, 3);
        case 0x2568 -> arms(graphics, x, y, width, height, light, 3, 1, 0, 1);
        case 0x256A -> arms(graphics, x, y, width, height, light, 1, 3, 1, 3);
        case 0x256B -> arms(graphics, x, y, width, height, light, 3, 1, 3, 1);
        // Rounded corners are drawn as light square corners.
        case 0x256D -> arms(graphics, x, y, width, height, light, 0, 1, 1, 0);
        case 0x256E -> arms(graphics, x, y, width, height, light, 0, 0, 1, 1);
        case 0x256F -> arms(graphics, x, y, width, height, light, 1, 0, 0, 1);
        case 0x2570 -> arms(graphics, x, y, width, height, light, 1, 1, 0, 0);
        // Half lines.
        case 0x2574 -> arms(graphics, x, y, width, height, light, 0, 0, 0, 1);
        case 0x2575 -> arms(graphics, x, y, width, height, light, 1, 0, 0, 0);
        case 0x2576 -> arms(graphics, x, y, width, height, light, 0, 1, 0, 0);
        case 0x2577 -> arms(graphics, x, y, width, height, light, 0, 0, 1, 0);
        case 0x2578 -> arms(graphics, x, y, width, height, light, 0, 0, 0, 2);
        case 0x2579 -> arms(graphics, x, y, width, height, light, 2, 0, 0, 0);
        case 0x257A -> arms(graphics, x, y, width, height, light, 0, 2, 0, 0);
        case 0x257B -> arms(graphics, x, y, width, height, light, 0, 0, 2, 0);
        case 0x257C -> arms(graphics, x, y, width, height, light, 0, 2, 0, 1);
        case 0x257D -> arms(graphics, x, y, width, height, light, 1, 0, 2, 0);
        case 0x257E -> arms(graphics, x, y, width, height, light, 0, 1, 0, 2);
        case 0x257F -> arms(graphics, x, y, width, height, light, 2, 0, 1, 0);
        default -> {
            return false;
        }
        }
        return true;
    }

    private static void arms(Graphics2D graphics, int x, int y, int width, int height, int light, int up,
            int right, int down, int left) {
        int heavy = light + 1;
        if (up == 3) {
            vertical(graphics, x, y, width, height, light, true, false, true);
        } else if (up == 2) {
            vertical(graphics, x, y, width, height, heavy, true, false, false);
        } else if (up == 1) {
            vertical(graphics, x, y, width, height, light, true, false, false);
        }
        if (down == 3) {
            vertical(graphics, x, y, width, height, light, false, true, true);
        } else if (down == 2) {
            vertical(graphics, x, y, width, height, heavy, false, true, false);
        } else if (down == 1) {
            vertical(graphics, x, y, width, height, light, false, true, false);
        }
        if (left == 3) {
            horizontal(graphics, x, y, width, height, light, true, false, true);
        } else if (left == 2) {
            horizontal(graphics, x, y, width, height, heavy, true, false, false);
        } else if (left == 1) {
            horizontal(graphics, x, y, width, height, light, true, false, false);
        }
        if (right == 3) {
            horizontal(graphics, x, y, width, height, light, false, true, true);
        } else if (right == 2) {
            horizontal(graphics, x, y, width, height, heavy, false, true, false);
        } else if (right == 1) {
            horizontal(graphics, x, y, width, height, light, false, true, false);
        }
    }

    private static void horizontal(Graphics2D graphics, int x, int y, int width, int height, int thickness,
            boolean left, boolean right, boolean doubled) {
        int start = left ? x : x + width / 2;
        int end = right ? x + width : x + width / 2;
        if (doubled) {
            int top = y + (height - 3 * thickness) / 2;
            graphics.fillRect(start, top, end - start, thickness);
            graphics.fillRect(start, top + 2 * thickness, end - start, thickness);
        } else {
            graphics.fillRect(start, y + (height - thickness) / 2, end - start, thickness);
        }
    }

    private static void vertical(Graphics2D graphics, int x, int y, int width, int height, int thickness,
            boolean up, boolean down, boolean doubled) {
        int start = up ? y : y + height / 2;
        int end = down ? y + height : y + height / 2;
        if (doubled) {
            int left = x + (width - 3 * thickness) / 2;
            graphics.fillRect(left, start, thickness, end - start);
            graphics.fillRect(left + 2 * thickness, start, thickness, end - start);
        } else {
            graphics.fillRect(x + (width - thickness) / 2, start, thickness, end - start);
        }
    }

    private static int fraction(int size, int eighths) {
        return Math.max(1, Math.round(size * eighths / 8f));
    }

    /** Renders the three shade characters as their 25%, 50% and 75% dither patterns. */
    private static void shade(Graphics2D graphics, int x, int y, int width, int height, int level) {
        for (int py = 0; py < height; py++) {
            for (int px = 0; px < width; px++) {
                boolean ink = switch (level) {
                case 1 -> (px & 1) == 0 && (py & 1) == 0;
                case 2 -> ((px + py) & 1) == 0;
                default -> !((px & 1) == 0 && (py & 1) == 0);
                };
                if (ink) {
                    graphics.fillRect(x + px, y + py, 1, 1);
                }
            }
        }
    }
}
