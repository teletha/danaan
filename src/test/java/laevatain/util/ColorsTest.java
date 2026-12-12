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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.awt.Color;
import javax.swing.UIManager;
import org.junit.jupiter.api.Test;

class ColorsTest {
    @Test
    void parsesThreeDigitHex() {
        assertEquals(new Color(0xFF0000), Colors.parse("#f00"));
        assertEquals(new Color(0x11AA33), Colors.parse("#1a3"));
    }

    @Test
    void parsesFourDigitHexWithAlpha() {
        assertEquals(new Color(255, 0, 0, 136), Colors.parse("#f008"));
        assertEquals(new Color(0, 26, 255, 255), Colors.parse("#001aff"));
    }

    @Test
    void parsesSixDigitHex() {
        assertEquals(new Color(0x336699), Colors.parse("#336699"));
        assertEquals(new Color(0xAABBCC), Colors.parse("#AABBCC"));
    }

    @Test
    void parsesEightDigitHexWithAlpha() {
        assertEquals(new Color(0x33, 0x66, 0x99, 0x80), Colors.parse("#33669980"));
    }

    @Test
    void trimsSurroundingWhitespace() {
        assertEquals(Color.RED, Colors.parse("  #ff0000  "));
    }

    @Test
    void rejectsMalformedHex() {
        for (String invalid : new String[] {"#", "#1", "#12", "#12345", "#1234567", "#123456789", "#gg0000"}) {
            assertThrows(IllegalArgumentException.class, () -> Colors.parse(invalid), invalid);
        }
    }

    @Test
    void parsesRgbWithCommasAndSpaces() {
        assertEquals(Color.RED, Colors.parse("rgb(255, 0, 0)"));
        assertEquals(Color.RED, Colors.parse("rgb(255 0 0)"));
        assertEquals(new Color(1, 2, 3), Colors.parse("RGB(1,2,3)"));
    }

    @Test
    void parsesPercentages() {
        assertEquals(Color.RED, Colors.parse("rgb(100%, 0%, 0%)"));
        assertEquals(new Color(128, 128, 128), Colors.parse("rgb(50% 50% 50%)"));
    }

    @Test
    void parsesRgbaAlphaFraction() {
        assertEquals(new Color(0, 0, 255, 128), Colors.parse("rgba(0, 0, 255, 0.5)"));
        assertEquals(new Color(0, 0, 255, 255), Colors.parse("rgba(0, 0, 255, 1)"));
        assertEquals(new Color(0, 0, 255, 0), Colors.parse("rgba(0, 0, 255, 0)"));
    }

    @Test
    void acceptsByteAlphaAndPercentageAlpha() {
        assertEquals(new Color(0, 0, 255, 200), Colors.parse("rgba(0, 0, 255, 200)"));
        assertEquals(new Color(0, 0, 255, 128), Colors.parse("rgba(0, 0, 255, 50%)"));
    }

    @Test
    void clampsAndRoundsRgbChannels() {
        assertEquals(Color.RED, Colors.parse("rgb(300, -10, 0)"));
        assertEquals(new Color(13, 0, 0), Colors.parse("rgb(12.6, 0, 0)"));
    }

    @Test
    void parsesModernSlashSyntax() {
        assertEquals(new Color(0, 0, 255, 128), Colors.parse("rgb(0 0 255 / 0.5)"));
    }

    @Test
    void rejectsMalformedFunctionalNotation() {
        for (String invalid : new String[] {"rgb(1,2)", "rgb(1,2,3", "rgb(a,b,c)", "rgb(1,2,3,4,5)", "rgb()", "rgba(1,2,3,0.5,6)"}) {
            assertThrows(IllegalArgumentException.class, () -> Colors.parse(invalid), invalid);
        }
    }

    @Test
    void parsesCommonNamesCaseInsensitively() {
        assertEquals(Color.RED, Colors.parse("red"));
        assertEquals(Color.RED, Colors.parse("RED"));
        assertEquals(new Color(0, 0, 0, 0), Colors.parse("transparent"));
        assertEquals(Color.CYAN, Colors.parse("aqua"));
        assertEquals(Color.MAGENTA, Colors.parse("FUCHSIA"));
        assertEquals(Color.DARK_GRAY, Colors.parse("darkgrey"));
        assertEquals(new Color(0xFFD700), Colors.parse("gold"));
    }

    @Test
    void rejectsUnknownNamesAndEmptyInput() {
        for (String invalid : new String[] {null, "", "   ", "not-a-colour", "rebeccapurple"}) {
            assertThrows(IllegalArgumentException.class, () -> Colors.parse(invalid), String.valueOf(invalid));
        }
    }

    @Test
    void resolvesUiDefaultBeforeCss() {
        UIManager.put("colors.test", new Color(0x123456));
        try {
            assertEquals(new Color(0x123456), Colors.parse("colors.test"));
        } finally {
            UIManager.put("colors.test", null);
        }
    }

    @Test
    void fallsBackToCssWhenUiDefaultIsNotAColour() {
        UIManager.put("colors.test", "#00ff00");
        try {
            assertEquals(Color.GREEN, Colors.parse("colors.test"));
        } finally {
            UIManager.put("colors.test", null);
        }
    }

    @Test
    void rejectsNonColourUiDefault() {
        UIManager.put("colors.test", "not-a-colour");
        try {
            assertThrows(IllegalArgumentException.class, () -> Colors.parse("colors.test"));
        } finally {
            UIManager.put("colors.test", null);
        }
    }
}
