/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.util;

import java.awt.Color;
import java.util.Locale;
import javax.swing.UIManager;

/**
 * Colour parsing shared by the ARX helpers and any host code which reads colours from settings or
 * stylesheets. {@link #parse(String)} first looks up a Swing UI-default key and then treats the text
 * as a CSS literal. A value which is neither is a programming mistake, so the method throws
 * {@link IllegalArgumentException} instead of returning null.
 */
public final class Colors {
    private Colors() {
    }

    /**
     * Resolves a Swing UI-default key or a CSS colour literal. Accepted CSS forms are {@code #rgb},
     * {@code #rgba}, {@code #rrggbb}, {@code #rrggbbaa}, {@code rgb(...)} / {@code rgba(...)} with
     * comma, slash or space separated channels (percentages allowed), and common CSS colour names.
     * <p>
     * Alpha values in functional notation follow CSS (0 to 1); a value above 1 is treated as a
     * 0-255 byte for convenience.
     * </p>
     *
     * @param css the UI-default key or CSS colour text
     * @return the resolved colour
     * @throws IllegalArgumentException if the key is not a colour and the text is not a CSS colour
     */
    public static Color parse(String css) {
        String input = css;
        if (input != null) {
            Object uiValue = UIManager.get(input);
            if (uiValue instanceof Color uiColor) {
                return uiColor;
            }
            // Theme files often store a colour as a string under the key.
            if (uiValue instanceof String uiText && !uiText.equals(input)) {
                input = uiText;
            }
            String value = input.trim();
            if (!value.isEmpty()) {
                if (value.charAt(0) == '#') {
                    Color parsed = parseHex(value.substring(1));
                    if (parsed != null) {
                        return parsed;
                    }
                } else {
                    String lower = value.toLowerCase(Locale.ROOT);
                    if (lower.startsWith("rgb(") || lower.startsWith("rgba(")) {
                        Color parsed = parseFunctional(value);
                        if (parsed != null) {
                            return parsed;
                        }
                    } else {
                        Color named = namedColor(lower);
                        if (named != null) {
                            return named;
                        }
                    }
                }
            }
        }
        throw new IllegalArgumentException("Not a CSS colour: " + css);
    }

    /** Expands the short CSS hex forms and validates every digit. */
    private static Color parseHex(String hex) {
        int length = hex.length();
        if (length != 3 && length != 4 && length != 6 && length != 8) {
            return null;
        }
        int[] digits = new int[length];
        for (int index = 0; index < length; index++) {
            int digit = Character.digit(hex.charAt(index), 16);
            if (digit < 0) {
                return null;
            }
            digits[index] = digit;
        }
        if (length < 5) {
            int alpha = length == 4 ? digits[3] * 17 : 255;
            return new Color(digits[0] * 17, digits[1] * 17, digits[2] * 17, alpha);
        }
        int alpha = length == 8 ? digits[6] * 16 + digits[7] : 255;
        return new Color(digits[0] * 16 + digits[1], digits[2] * 16 + digits[3], digits[4] * 16 + digits[5], alpha);
    }

    /** Reads the three or four channels of {@code rgb()} / {@code rgba()}. */
    private static Color parseFunctional(String value) {
        int open = value.indexOf('(');
        if (open < 0 || !value.endsWith(")")) {
            return null;
        }
        String body = value.substring(open + 1, value.length() - 1).trim();
        if (body.isEmpty()) {
            return null;
        }
        int[] channels = new int[4];
        int count = 0;
        for (String part : body.split("[,\\s/]+")) {
            if (part.isEmpty()) {
                continue;
            }
            if (count == 4) {
                return null;
            }
            boolean percent = part.endsWith("%");
            String number = percent ? part.substring(0, part.length() - 1) : part;
            double parsed;
            try {
                parsed = Double.parseDouble(number);
            } catch (NumberFormatException invalid) {
                return null;
            }
            if (percent) {
                parsed = parsed * 255 / 100;
            }
            if (count < 3) {
                channels[count++] = clamp(parsed);
            } else {
                // CSS uses 0..1 for alpha; accept 0..255 as well for hand-written values.
                channels[3] = (!percent && parsed <= 1) ? (int) Math.round(parsed * 255) : clamp(parsed);
                count++;
            }
        }
        if (count < 3) {
            return null;
        }
        return new Color(channels[0], channels[1], channels[2], count == 4 ? channels[3] : 255);
    }

    private static int clamp(double value) {
        return Math.max(0, Math.min(255, (int) Math.round(value)));
    }

    /** The small set of CSS names used in hand-written styles and theme files. */
    private static Color namedColor(String lower) {
        return switch (lower) {
            case "transparent" -> new Color(0, 0, 0, 0);
            case "black" -> Color.BLACK;
            case "white" -> Color.WHITE;
            case "red" -> Color.RED;
            case "green" -> new Color(0x008000);
            case "lime" -> new Color(0x00FF00);
            case "blue" -> Color.BLUE;
            case "yellow" -> Color.YELLOW;
            case "cyan", "aqua" -> Color.CYAN;
            case "magenta", "fuchsia" -> Color.MAGENTA;
            case "gray", "grey" -> Color.GRAY;
            case "darkgray", "darkgrey" -> Color.DARK_GRAY;
            case "lightgray", "lightgrey" -> Color.LIGHT_GRAY;
            case "silver" -> new Color(0xC0C0C0);
            case "maroon" -> new Color(0x800000);
            case "olive" -> new Color(0x808000);
            case "purple" -> new Color(0x800080);
            case "teal" -> new Color(0x008080);
            case "navy" -> new Color(0x000080);
            case "orange" -> new Color(0xFFA500);
            case "pink" -> new Color(0xFFC0CB);
            case "gold" -> new Color(0xFFD700);
            default -> null;
        };
    }
}
