/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.List;

import javax.swing.AbstractButton;
import javax.swing.Action;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import laevatain.component.ARXTextArea;
import laevatain.preference.Theme;

class ComposerTest {

    @Test
    void shiftEnterInsertsNewlineAndEnterSendsEvenWhileBusy() throws Exception {
        javax.swing.LookAndFeel previous = UIManager.getLookAndFeel();
        List<String> sent = new ArrayList<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(new FlatLightLaf());
                    Theme.install();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                try {
                    Composer composer = new Composer(new Composer.Listener() {
                        @Override
                        public void send(String text, List<tuatha.de.danaan.opencode.Attachment> attachments) {
                            sent.add(text);
                        }

                        @Override
                        public void stop() {
                        }
                    });
                    ARXTextArea input = (ARXTextArea) field(composer, "input");
                    AbstractButton send = (AbstractButton) field(composer, "send");
                    input.setText("line one");
                    Action newline = input.getActionMap().get("opencode-newline");
                    assertTrue(newline != null, "Shift+Enter newline action must be bound");
                    newline.actionPerformed(null);
                    assertEquals("line one\n", input.getText());

                    input.setText("follow up");
                    composer.setBusy(true);
                    assertTrue(send.isEnabled(), "Send must stay enabled while the agent is working");
                    Action submit = input.getActionMap().get("opencode-send");
                    submit.actionPerformed(null);
                    assertEquals(List.of("follow up"), sent);
                    assertFalse(sent.isEmpty());
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(previous);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
    }

    @Test
    void arrowsBrowseTheInputHistory() throws Exception {
        javax.swing.LookAndFeel previous = UIManager.getLookAndFeel();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(new FlatLightLaf());
                    Theme.install();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                try {
                    Composer composer = new Composer(new Composer.Listener() {
                        @Override
                        public void send(String text, List<tuatha.de.danaan.opencode.Attachment> attachments) {
                        }

                        @Override
                        public void stop() {
                        }
                    });
                    ARXTextArea input = (ARXTextArea) field(composer, "input");
                    Action submit = input.getActionMap().get("opencode-send");
                    Action up = input.getActionMap().get("opencode-history-up");
                    Action down = input.getActionMap().get("opencode-history-down");
                    input.setText("first\nmessage");
                    submit.actionPerformed(null);
                    composer.clearInput();
                    input.setText("second");
                    submit.actionPerformed(null);
                    composer.clearInput();
                    assertEquals("", input.getText());

                    up.actionPerformed(null);
                    assertEquals("second", input.getText());
                    up.actionPerformed(null);
                    assertEquals("first\nmessage", input.getText());
                    up.actionPerformed(null);
                    assertEquals("first\nmessage", input.getText());
                    down.actionPerformed(null);
                    assertEquals("second", input.getText());
                    down.actionPerformed(null);
                    assertEquals("", input.getText());

                    // On a later line, Up moves the caret instead of replacing the draft.
                    input.setText("line1\nline2");
                    input.setCaretPosition(input.getText().length());
                    up.actionPerformed(null);
                    assertEquals("line1\nline2", input.getText());
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(previous);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
    }

    private static Object field(Object owner, String name) throws Exception {
        Field field = owner.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
}
