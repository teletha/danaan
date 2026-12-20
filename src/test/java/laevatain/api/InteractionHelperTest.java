/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Cursor;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class InteractionHelperTest {

    static final class Panel extends JPanel implements InteractionHelper<Panel> {
    }

    @Test
    void cursorHelpersSetOverrideAndRestoreInheritedCursor() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel parent = new JPanel();
            parent.setCursor(Cursor.getPredefinedCursor(Cursor.TEXT_CURSOR));
            Panel child = new Panel();
            parent.add(child);

            assertEquals(Cursor.TEXT_CURSOR, child.getCursor().getType());

            assertSame(child, child.handCursor());
            assertEquals(Cursor.HAND_CURSOR, child.getCursor().getType());

            assertSame(child, child.cursor(Cursor.getPredefinedCursor(Cursor.CROSSHAIR_CURSOR)));
            assertEquals(Cursor.CROSSHAIR_CURSOR, child.getCursor().getType());

            assertSame(child, child.cursor(null));
            assertEquals(Cursor.TEXT_CURSOR, child.getCursor().getType());
        });
    }

    @Test
    void tooltipFocusNameAndClientPropertyUpdateAndClear() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel panel = new Panel();
            List<Object[]> changes = new ArrayList<>();
            panel.addPropertyChangeListener("flatlaf.style", event -> changes.add(new Object[] {event.getOldValue(), event.getNewValue()}));

            assertSame(panel, panel.tooltip("tip").focusable(false).name("node").clientProperty("flatlaf.style", "arc: 8"));
            assertEquals("tip", panel.getToolTipText());
            assertFalse(panel.isFocusable());
            assertEquals("node", panel.getName());
            assertEquals("arc: 8", panel.getClientProperty("flatlaf.style"));
            assertEquals(1, changes.size());
            assertNull(changes.get(0)[0]);
            assertEquals("arc: 8", changes.get(0)[1]);

            assertSame(panel, panel.tooltip(null).focusable(true).name(null).clientProperty("flatlaf.style", null));
            assertNull(panel.getToolTipText());
            assertTrue(panel.isFocusable());
            assertNull(panel.getName());
            assertNull(panel.getClientProperty("flatlaf.style"));
            assertEquals(2, changes.size());
            assertEquals("arc: 8", changes.get(1)[0]);
            assertNull(changes.get(1)[1]);
        });
    }
}
