/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.awt.Color;
import java.awt.Font;
import java.awt.font.TextAttribute;
import javax.swing.JPanel;
import javax.swing.UIManager;
import org.junit.jupiter.api.Test;

class StyleHelperTest {
    static final class Panel extends JPanel implements StyleHelper<Panel> {
    }

    @Test
    void fontSetsFamilyAndSizeWhileKeepingStyle() {
        Panel panel = new Panel();
        panel.setFont(new Font(Font.DIALOG, Font.BOLD, 13));
        panel.font("Dialog", 17);
        assertEquals("Dialog", panel.getFont().getFamily());
        assertEquals(Font.BOLD, panel.getFont().getStyle());
        assertEquals(17, panel.getFont().getSize());
    }

    @Test
    void fontWithBlankFamilyOnlyChangesSize() {
        Panel panel = new Panel();
        panel.setFont(new Font(Font.DIALOG, Font.PLAIN, 13));
        panel.font("  ", 21);
        assertEquals("Dialog", panel.getFont().getFamily());
        assertEquals(21, panel.getFont().getSize());
    }

    @Test
    void fontSetsCssWeight() {
        Panel panel = new Panel();
        panel.font("Dialog", 17, 700);
        assertEquals("Dialog", panel.getFont().getFamily());
        assertEquals(17, panel.getFont().getSize());
        assertEquals(TextAttribute.WEIGHT_BOLD, panel.getFont().getAttributes().get(TextAttribute.WEIGHT));
        panel.font("Dialog", 12, 400);
        assertNotEquals(TextAttribute.WEIGHT_BOLD, panel.getFont().getAttributes().get(TextAttribute.WEIGHT));
    }

    @Test
    void fontSizeNeverGoesBelowOne() {
        Panel panel = new Panel();
        panel.fontSize(0);
        assertEquals(1, panel.getFont().getSize());
    }

    @Test
    void colourStringsResolveCssAndUiDefaults() {
        Panel panel = new Panel();
        panel.background("#123456").color("rgb(255, 0, 0)");
        assertEquals(new Color(0x123456), panel.getBackground());
        assertEquals(Color.RED, panel.getForeground());
        UIManager.put("style.test", new Color(0x00FF00));
        try {
            panel.color("style.test");
            assertEquals(Color.GREEN, panel.getForeground());
        } finally {
            UIManager.put("style.test", null);
        }
    }
}
