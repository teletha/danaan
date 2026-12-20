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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;

import org.junit.jupiter.api.Test;

class ARXScrollPaneTest {

    @Test
    void defaultChromeAndViewportFollowThePane() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JLabel view = new JLabel("content");
            ARXScrollPane scroll = new ARXScrollPane(view);

            assertNull(scroll.getBorder());
            assertTrue(scroll.isOpaque());
            assertTrue(scroll.getViewport().isOpaque());
            assertEquals(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER, scroll.getHorizontalScrollBarPolicy());
            assertEquals(28, scroll.getVerticalScrollBar().getUnitIncrement());
            assertSame(view, scroll.getViewport().getView());

            Color background = new Color(0x123456);
            assertSame(scroll, scroll.background(background));
            assertSame(background, scroll.getBackground());
            assertSame(background, scroll.getViewport().getBackground());

            assertSame(scroll, scroll.opaque(false));
            assertFalse(scroll.isOpaque());
            assertFalse(scroll.getViewport().isOpaque());

            JPanel replacement = new JPanel();
            assertSame(scroll, scroll.view(replacement));
            assertSame(replacement, scroll.getViewport().getView());
        });
    }

    @Test
    void updateUiKeepsCustomBorderBackgroundAndWheelIncrement() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel view = new JPanel();
            ARXScrollPane scroll = new ARXScrollPane(view);
            Border custom = BorderFactory.createLineBorder(Color.RED, 3);
            Color background = new Color(0x224466);

            assertSame(scroll, scroll.border(custom));
            scroll.background(background).opaque(false);
            scroll.updateUI();

            assertSame(custom, scroll.getBorder());
            assertSame(background, scroll.getBackground());
            assertSame(background, scroll.getViewport().getBackground());
            assertFalse(scroll.isOpaque());
            assertFalse(scroll.getViewport().isOpaque());
            assertEquals(28, scroll.getVerticalScrollBar().getUnitIncrement());
            assertSame(view, scroll.getViewport().getView());

            assertSame(scroll, scroll.border((Border) null));
            scroll.updateUI();
            assertNull(scroll.getBorder());
        });
    }
}
