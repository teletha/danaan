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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.FlowLayout;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.LayoutManager;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class ARXPanelTest {

    @Test
    void constructorsKeepJPanelDefaultsAndHonourLayoutAndBuffering() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXPanel plain = new ARXPanel();
            assertInstanceOf(FlowLayout.class, plain.getLayout());
            assertTrue(plain.isOpaque());

            BorderLayout border = new BorderLayout();
            ARXPanel withLayout = new ARXPanel(border);
            assertSame(border, withLayout.getLayout());

            ARXPanel notBuffered = new ARXPanel(false);
            assertFalse(notBuffered.isDoubleBuffered());

            GridLayout grid = new GridLayout(1, 2);
            ARXPanel configured = new ARXPanel(grid, false);
            assertSame(grid, configured.getLayout());
            assertFalse(configured.isDoubleBuffered());

            LayoutManager none = null;
            assertNull(new ARXPanel(none).getLayout());
        });
    }

    @Test
    void fluentChildrenAndStylingChainReturnThePanelAndComposeBorders() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXPanel panel = new ARXPanel();
            JPanel first = new JPanel();
            JPanel second = new JPanel();
            assertSame(panel, panel.children(first, second));
            assertEquals(2, panel.getComponentCount());
            assertSame(first, panel.getComponent(0));
            assertSame(second, panel.getComponent(1));

            Color background = new Color(0x123456);
            assertSame(panel, panel.opaque(false).background(background).name("card").tooltip("Details")
                    .focusable(false).disabled(true).handCursor().clientProperty("key", "value")
                    .border(Color.RED, 2).margin(5, 6, 7, 8).padding(1, 2, 3, 4));
            assertFalse(panel.isOpaque());
            assertEquals(background, panel.getBackground());
            assertEquals("card", panel.getName());
            assertEquals("Details", panel.getToolTipText());
            assertFalse(panel.isFocusable());
            assertFalse(panel.isEnabled());
            assertEquals(Cursor.HAND_CURSOR, panel.getCursor().getType());
            assertEquals("value", panel.getClientProperty("key"));
            assertEquals(new Insets(8, 14, 12, 10), panel.getInsets());

            assertSame(panel, panel.removeChildren());
            assertEquals(0, panel.getComponentCount());
            assertNull(first.getParent());
            assertNull(second.getParent());
        });
    }
}
