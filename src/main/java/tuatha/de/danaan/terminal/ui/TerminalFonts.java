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

import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import com.formdev.flatlaf.util.UIScale;

import tuatha.de.danaan.setting.ConsoleSettings;

/** Resolves the console typeface and the families offered in the settings. */
public final class TerminalFonts {

    /** The combo entry which means "use the first installed terminal family". */
    public static final String AUTOMATIC = "自動";

    /** Screen faces which stay crisp and tile well, in the order the automatic choice tries them. */
    private static final List<String> PREFERRED = List.of("UDEV Gothic", "UDEV Gothic NF", "JetBrains Mono",
            "Cascadia Mono", "Consolas");

    /** Symbol and Nerd Font faces consulted when the configured face has no glyph. */
    private static final List<String> SYMBOLS = List.of("Cascadia Mono NF", "Cascadia Code NF",
            "JetBrainsMono NF", "JetBrains Mono NF", "FiraCode NF", "Hack NF", "HackGen Console NF",
            "HackGen35 Console NF", "PlemolJP Console NF", "FirgeNerd Console", "Bizin Gothic NF",
            "UDEV Gothic NF", "Symbols Nerd Font", "Symbols Nerd Font Mono", "Segoe UI Symbol", "Segoe UI Emoji");

    private static volatile Set<String> installed;

    private static volatile List<String> choices;

    private static volatile List<String> fallbackFamilies;

    private TerminalFonts() {
    }

    /** The configured console font, or the first installed preferred face when none is saved. */
    public static Font font() {
        ConsoleSettings settings = ConsoleSettings.get();
        int size = UIScale.scale(settings.fontSize.get());
        Set<String> available = installed();
        String saved = settings.fontFamily.get();
        if (saved != null && !saved.isBlank() && available.contains(saved)) {
            return new Font(saved, Font.PLAIN, size);
        }
        for (String family : PREFERRED) {
            if (available.contains(family)) {
                return new Font(family, Font.PLAIN, size);
            }
        }
        return new Font(Font.MONOSPACED, Font.PLAIN, size);
    }

    /**
     * Resolves a face which can draw the text when the configured console face has no glyph for it.
     * Nerd Font icons are private-use code points, so a terminal needs an explicit fallback chain:
     * Java does not search other fonts for a physical face the way Windows Terminal's DirectWrite
     * stack does.
     */
    public static Font fallback(String text, boolean bold, boolean italic) {
        if (text == null || text.isEmpty()) {
            return null;
        }
        int size = UIScale.scale(ConsoleSettings.get().fontSize.get());
        int style = (bold ? Font.BOLD : Font.PLAIN) | (italic ? Font.ITALIC : Font.PLAIN);
        for (String family : fallbackFamilies()) {
            Font font = new Font(family, Font.PLAIN, size);
            if (font.canDisplayUpTo(text) < 0) {
                return font.deriveFont(style);
            }
        }
        Font logical = new Font(Font.MONOSPACED, Font.PLAIN, size);
        return logical.canDisplayUpTo(text) < 0 ? logical.deriveFont(style) : null;
    }

    /** The families offered in settings: automatic, the preferred faces, then other monospaced faces. */
    public static List<String> choices() {
        List<String> cached = choices;
        if (cached != null) {
            return cached;
        }
        List<String> families = new ArrayList<>();
        families.add(AUTOMATIC);
        for (String family : PREFERRED) {
            if (installed().contains(family)) {
                families.add(family);
            }
        }
        List<String> others = new ArrayList<>();
        for (String family : installed()) {
            if (!PREFERRED.contains(family) && monospaced(family)) {
                others.add(family);
            }
        }
        others.sort(String.CASE_INSENSITIVE_ORDER);
        families.addAll(others);
        List<String> result = List.copyOf(families);
        choices = result;
        return result;
    }

    private static Set<String> installed() {
        Set<String> cached = installed;
        if (cached == null) {
            cached = new HashSet<>(List.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()));
            installed = cached;
        }
        return cached;
    }

    /** Symbol faces first, then every installed face in a stable order. */
    private static List<String> fallbackFamilies() {
        List<String> cached = fallbackFamilies;
        if (cached != null) {
            return cached;
        }
        Set<String> available = installed();
        List<String> families = new ArrayList<>();
        for (String family : SYMBOLS) {
            if (available.contains(family) && !families.contains(family)) {
                families.add(family);
            }
        }
        List<String> all = new ArrayList<>(available);
        all.sort(String.CASE_INSENSITIVE_ORDER);
        for (String family : all) {
            if (!families.contains(family)) {
                families.add(family);
            }
        }
        List<String> result = List.copyOf(families);
        fallbackFamilies = result;
        return result;
    }

    /** A terminal face needs one advance for every ASCII glyph or the cell grid falls apart. */
    private static boolean monospaced(String family) {
        BufferedImage image = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            Font font = new Font(family, Font.PLAIN, 14);
            if (!font.canDisplay('M')) {
                return false;
            }
            FontMetrics metrics = graphics.getFontMetrics(font);
            int width = metrics.charWidth('M');
            return width > 0 && width == metrics.charWidth('i') && width == metrics.charWidth('W')
                    && width == metrics.charWidth('0');
        } finally {
            graphics.dispose();
        }
    }
}
