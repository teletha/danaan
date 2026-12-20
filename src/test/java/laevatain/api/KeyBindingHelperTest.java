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

import static javax.swing.JComponent.*;
import static org.junit.jupiter.api.Assertions.*;

import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.AbstractAction;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import laevatain.component.ARXPanel;

class KeyBindingHelperTest {

    @Test
    void replacesOnlyTheMatchingStrokeAndFocusCondition() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TestPanel panel = new TestPanel();
            KeyStroke edited = KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, InputEvent.CTRL_DOWN_MASK);
            KeyStroke remaining = KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0);
            List<String> calls = new ArrayList<>();
            panel.getInputMap(WHEN_FOCUSED).put(edited, "shared");
            panel.getInputMap(WHEN_FOCUSED).put(remaining, "shared");
            panel.getActionMap().put("shared", new AbstractAction() {
                @Override
                public void actionPerformed(ActionEvent event) {
                    calls.add("existing");
                }
            });

            assertSame(panel, panel.onKeyStroke(edited, () -> calls.add("old")));
            Object actionKey = panel.getInputMap(WHEN_FOCUSED).get(edited);
            panel.onKeyStroke(edited, () -> calls.add("focused"));
            KeyBindingHelper.bind(panel, WHEN_ANCESTOR_OF_FOCUSED_COMPONENT, edited, () -> calls.add("ancestor"));
            assertEquals(actionKey, panel.getInputMap(WHEN_FOCUSED).get(edited));

            assertTrue(panel.press(edited, WHEN_FOCUSED));
            assertTrue(panel.press(edited, WHEN_ANCESTOR_OF_FOCUSED_COMPONENT));
            assertTrue(panel.press(remaining, WHEN_FOCUSED));
            assertEquals(List.of("focused", "ancestor", "existing"), calls);
        });
    }

    private static final class TestPanel extends ARXPanel {

        boolean press(KeyStroke stroke, int condition) {
            var event = new KeyEvent(this, KeyEvent.KEY_PRESSED, 0, stroke.getModifiers(), stroke.getKeyCode(), KeyEvent.CHAR_UNDEFINED);
            return processKeyBinding(stroke, event, condition, true);
        }
    }
}
