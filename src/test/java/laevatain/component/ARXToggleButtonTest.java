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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Cursor;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JComponent;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import laevatain.preference.Theme;

class ARXToggleButtonTest {

    @Test
    void selectsOneOptionAndNotifiesOnlyWhenItChanges() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXToggleButton<String> toggle = new ARXToggleButton<>("Return", "One way");
            assertEquals(2, toggle.getItemCount());
            assertEquals("Return", toggle.getSelectedItem());

            List<String> changes = new ArrayList<>();
            toggle.onSelected(changes::add);
            assertSame(toggle, toggle.selectedIndex(1));
            assertEquals("One way", toggle.getSelectedItem());
            assertEquals(List.of("One way"), changes);

            toggle.setSelectedIndex(1);
            assertEquals(List.of("One way"), changes);

            assertSame(toggle, toggle.selectedItem("Return"));
            assertEquals(List.of("One way", "Return"), changes);
            assertThrows(IllegalArgumentException.class, () -> toggle.setSelectedIndex(2));
            assertThrows(IllegalArgumentException.class, () -> toggle.setSelectedItem("Other"));
        });
    }

    @Test
    void arrowKeysMoveTheSelection() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(7, 6, 7, 6));
            ARXToggleButton<String> toggle = new ARXToggleButton<>("Return", "One way");
            activate(toggle, KeyEvent.VK_RIGHT);
            assertEquals(1, toggle.getSelectedIndex());
            activate(toggle, KeyEvent.VK_LEFT);
            assertEquals(0, toggle.getSelectedIndex());
            assertTrue(toggle.getPreferredSize().width > 0);
            assertTrue(toggle.getPreferredSize().height > 0);
        });
    }

    @Test
    void usesAHandCursorWhileEnabled() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXToggleButton<String> toggle = new ARXToggleButton<>("Return", "One way");
            assertEquals(Cursor.HAND_CURSOR, toggle.getCursor().getType());
            toggle.setEnabled(false);
            assertEquals(Cursor.DEFAULT_CURSOR, toggle.getCursor().getType());
            toggle.setEnabled(true);
            assertEquals(Cursor.HAND_CURSOR, toggle.getCursor().getType());
        });
    }

    private static void activate(ARXToggleButton<?> toggle, int keyCode) {
        Object key = toggle.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(keyCode, 0));
        toggle.getActionMap().get(key).actionPerformed(new ActionEvent(toggle, ActionEvent.ACTION_PERFORMED, "key"));
    }
}
