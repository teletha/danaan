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

import java.awt.event.KeyEvent;
import java.awt.event.KeyListener;
import java.util.ArrayList;
import java.util.List;

import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.JTextComponent;

import org.junit.jupiter.api.Test;

import kiss.Variable;

class ARXTextAreaTest {

    @Test
    void wrapWordsEnablesLineAndWordWrappingWhileKeepingTheConcreteType() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXTextArea area = new ARXTextArea(3, 20);
            assertFalse(area.getLineWrap());
            assertFalse(area.getWrapStyleWord());

            assertSame(area, area.wrapWords());
            assertTrue(area.getLineWrap());
            assertTrue(area.getWrapStyleWord());

            assertSame(area, area.lineWrap(false));
            assertFalse(area.getLineWrap());
            assertTrue(area.getWrapStyleWord());

            assertSame(area, area.wrapStyleWord(false).lineWrap(true));
            assertTrue(area.getLineWrap());
            assertFalse(area.getWrapStyleWord());
        });
    }

    @Test
    void liveTextFollowsUpdatesRebindsAndClearsToEmpty() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> live = Variable.of("First");
            ARXTextArea area = new ARXTextArea(3, 20);
            assertSame(area, area.bindText(live));
            assertEquals("First", area.getText());

            live.set("Second");
            assertEquals("Second", area.getText());

            Variable<String> replacement = Variable.of("Other");
            assertSame(area, area.bindText(replacement));
            live.set("Ignored");
            assertEquals("Other", area.getText());

            area.text("Manual");
            replacement.set("Updated");
            assertEquals("Updated", area.getText());

            assertSame(area, area.bindText(null));
            assertEquals("", area.getText());
            replacement.set("Ignored too");
            assertEquals("", area.getText());
        });
    }

    @Test
    void documentChangesReportInsertAndRemoveSnapshots() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXTextArea area = new ARXTextArea(2, 10);
            List<String> snapshots = new ArrayList<>();
            assertSame(area, area.onDocumentChange(() -> snapshots.add(area.getText())));
            try {
                area.getDocument().insertString(0, "Hello", null);
                area.getDocument().insertString(5, " world", null);
                area.getDocument().remove(0, 6);
            } catch (BadLocationException e) {
                throw new AssertionError(e);
            }
            assertEquals(List.of("Hello", "Hello world", "world"), snapshots);
        });
    }

    @Test
    void emptyEdgeDeleteKeysAreConsumedWhileRealDeletesAndSelectionsPassThrough() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXTextArea area = new ARXTextArea(2, 10);
            assertTrue(area.getKeyListeners().length > 0, "ARXTextArea should install its key listener");
            assertTrue(press(area, KeyEvent.VK_BACK_SPACE).isConsumed());
            assertTrue(press(area, KeyEvent.VK_DELETE).isConsumed());

            area.setText("abc");
            area.setCaretPosition(0);
            assertTrue(press(area, KeyEvent.VK_BACK_SPACE).isConsumed());
            assertFalse(press(area, KeyEvent.VK_DELETE).isConsumed());

            area.setCaretPosition(3);
            assertFalse(press(area, KeyEvent.VK_BACK_SPACE).isConsumed());
            assertTrue(press(area, KeyEvent.VK_DELETE).isConsumed());

            area.select(0, 2);
            assertFalse(press(area, KeyEvent.VK_BACK_SPACE).isConsumed());
            assertFalse(press(area, KeyEvent.VK_DELETE).isConsumed());
        });
    }

    private static KeyEvent press(JTextComponent text, int keyCode) {
        KeyEvent event = new KeyEvent(text, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0, keyCode,
                KeyEvent.CHAR_UNDEFINED);
        for (KeyListener listener : text.getKeyListeners()) {
            listener.keyPressed(event);
        }
        return event;
    }
}
