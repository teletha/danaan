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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JTextField;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import laevatain.component.ARXSearchField;
import laevatain.component.ARXTextField;

class TextHelperTest {

    @Test
    void emptyFieldSwallowsBothDeletionKeys() {
        JTextField empty = new JTextField();
        assertTrue(TextHelper.consumes(empty, KeyEvent.VK_BACK_SPACE));
        assertTrue(TextHelper.consumes(empty, KeyEvent.VK_DELETE));
        assertFalse(TextHelper.consumes(empty, KeyEvent.VK_A));
    }

    @Test
    void aCaretAtOneEndOnlySwallowsTheKeyWhichWouldDoNothing() {
        JTextField field = new JTextField("abc");
        field.setCaretPosition(0);
        assertTrue(TextHelper.consumes(field, KeyEvent.VK_BACK_SPACE));
        assertFalse(TextHelper.consumes(field, KeyEvent.VK_DELETE));

        field.setCaretPosition(3);
        assertFalse(TextHelper.consumes(field, KeyEvent.VK_BACK_SPACE));
        assertTrue(TextHelper.consumes(field, KeyEvent.VK_DELETE));

        field.setCaretPosition(1);
        assertFalse(TextHelper.consumes(field, KeyEvent.VK_BACK_SPACE));
        assertFalse(TextHelper.consumes(field, KeyEvent.VK_DELETE));
    }

    @Test
    void aSelectionCanAlwaysBeDeleted() {
        JTextField field = new JTextField("abc");
        field.select(0, 2);
        assertFalse(TextHelper.consumes(field, KeyEvent.VK_BACK_SPACE));
        assertFalse(TextHelper.consumes(field, KeyEvent.VK_DELETE));
    }

    @Test
    void arxFieldsInstallTheListener() {
        for (JTextField field : new JTextField[] {new ARXTextField(), new ARXSearchField("Search", null)}) {
            assertTrue(TextHelper.consumes(field, KeyEvent.VK_BACK_SPACE),
                    field.getClass().getSimpleName() + " decision");
            assertTrue(field.getKeyListeners().length > 0,
                    field.getClass().getSimpleName() + " has no key listener");
            // A component without a peer does not receive dispatched events, so call the installed
            // listener the way Swing would and check that it consumes the key.
            KeyEvent event = pressed(field, KeyEvent.VK_BACK_SPACE);
            for (java.awt.event.KeyListener listener : field.getKeyListeners()) {
                listener.keyPressed(event);
            }
            assertTrue(event.isConsumed(), field.getClass().getSimpleName() + " should not beep");
        }
    }

    @Test
    void documentChangeObservesBothInsertingAndRemovingText() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXTextField field = new ARXTextField();
            List<String> values = new ArrayList<>();
            assertSame(field, field.onDocumentChange(() -> values.add(field.getText())).text("sample").text(""));
            assertEquals(List.of("sample", ""), values);
        });
    }

    private static KeyEvent pressed(JTextField field, int key) {
        return new KeyEvent(field, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, key,
                KeyEvent.CHAR_UNDEFINED);
    }
}
