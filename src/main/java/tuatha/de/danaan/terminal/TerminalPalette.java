/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal;

import java.awt.Color;

import laevatain.preference.Theme;

/**
 * The terminal's 256-colour palette expressed with the active ToyBox palette. The first sixteen
 * entries are what a shell such as Nushell selects by name; the rest are the conventional colour
 * cube and greyscale ramp so 256-colour output still has the expected shape.
 */
public final class TerminalPalette {

    static final int SIZE = 256;

    private final byte[] colors = new byte[SIZE * 3];

    private final int foreground;

    private final int background;

    private final int cursor;

    private final boolean dark = Theme.isDark();

    private TerminalPalette() {
        Color background = Theme.BACKGROUND;
        Color foreground = Theme.TEXT;
        Color accent = Theme.ACCENT;
        Color danger = Theme.DANGER;
        Color gold = Theme.GOLD;
        Color muted = Theme.MUTED;
        Color faint = Theme.FAINT;
        Color green = new Color(dark ? 0x8FD6A0 : 0x2F7D4F);
        Color magenta = new Color(dark ? 0xD3A6F5 : 0x8B3FA6);
        Color cyan = new Color(dark ? 0x7FD4CD : 0x0F7C86);

        if (dark) {
            set(0, Theme.mix(background, foreground, 0.14));
            set(1, danger);
            set(2, green);
            set(3, gold);
            set(4, accent);
            set(5, magenta);
            set(6, cyan);
            set(7, Theme.mix(foreground, background, 0.16));
            set(8, Theme.mix(faint, background, 0.35));
            set(9, Theme.mix(danger, foreground, 0.30));
            set(10, Theme.mix(green, foreground, 0.30));
            set(11, Theme.mix(gold, foreground, 0.30));
            set(12, Theme.mix(accent, foreground, 0.30));
            set(13, Theme.mix(magenta, foreground, 0.30));
            set(14, Theme.mix(cyan, foreground, 0.30));
            set(15, foreground);
        } else {
            set(0, Theme.mix(foreground, background, 0.12));
            set(1, danger);
            set(2, green);
            set(3, gold);
            set(4, accent);
            set(5, magenta);
            set(6, cyan);
            set(7, muted);
            set(8, faint);
            // On a light background "bright" means more contrast, so move towards the ink colour.
            set(9, Theme.mix(danger, foreground, 0.20));
            set(10, Theme.mix(green, foreground, 0.20));
            set(11, Theme.mix(gold, foreground, 0.20));
            set(12, Theme.mix(accent, foreground, 0.20));
            set(13, Theme.mix(magenta, foreground, 0.20));
            set(14, Theme.mix(cyan, foreground, 0.20));
            set(15, foreground);
        }

        standardColors();
        this.background = packed(background);
        this.foreground = packed(foreground);
        this.cursor = packed(accent);
    }

    /** The palette for the palette currently installed by {@link Theme}. */
    static TerminalPalette current() {
        return new TerminalPalette();
    }

    /** Resolves a palette sample for settings previews; -1 selects the default text color. */
    public static Color previewColor(int index) {
        return new Color(current().rgb(index));
    }

    int rgb(int index) {
        if (index < 0) {
            return foreground;
        }
        int offset = index * 3;
        return Byte.toUnsignedInt(colors[offset]) << 16 | Byte.toUnsignedInt(colors[offset + 1]) << 8
                | Byte.toUnsignedInt(colors[offset + 2]);
    }

    /** The three bytes of one RGB entry, packed as 0xRRGGBB. */
    int foreground() {
        return foreground;
    }

    int background() {
        return background;
    }

    int cursor() {
        return cursor;
    }

    boolean dark() {
        return dark;
    }

    /** The 256 RGB triples expected by the terminal's palette option. */
    byte[] colors() {
        return colors;
    }

    private void standardColors() {
        int[] levels = {0, 95, 135, 175, 215, 255};
        for (int index = 0; index < 216; index++) {
            set(16 + index, new Color(levels[index / 36], levels[(index / 6) % 6], levels[index % 6]));
        }
        for (int index = 0; index < 24; index++) {
            int shade = 8 + index * 10;
            set(232 + index, new Color(shade, shade, shade));
        }
    }

    private void set(int index, Color color) {
        int offset = index * 3;
        colors[offset] = (byte) color.getRed();
        colors[offset + 1] = (byte) color.getGreen();
        colors[offset + 2] = (byte) color.getBlue();
    }

    private static int packed(Color color) {
        return (color.getRed() << 16) | (color.getGreen() << 8) | color.getBlue();
    }
}
