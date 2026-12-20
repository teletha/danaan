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
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.awt.Component;
import java.awt.Container;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.Action;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JRootPane;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import kiss.I;
import laevatain.preference.Theme;

class ARXDialogTest {

    private static final KeyStroke ESCAPE = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);

    private javax.swing.LookAndFeel previousLookAndFeel;

    private Object previousPadding;

    private String previousLanguage;

    @BeforeEach
    void installLookAndFeel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            previousLanguage = I.Lang.get();
            I.Lang.set("en");
            previousLookAndFeel = UIManager.getLookAndFeel();
            previousPadding = UIManager.get(Theme.Key.BUTTON_PADDING);
            FlatLightLaf.setup();
            UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(7, 6, 7, 6));
        });
    }

    @AfterEach
    void restoreLookAndFeel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            try {
                UIManager.put(Theme.Key.BUTTON_PADDING, previousPadding);
                if (previousLookAndFeel != null) {
                    UIManager.setLookAndFeel(previousLookAndFeel);
                }
            } catch (Exception e) {
                fail("Could not restore the previous look and feel", e);
            } finally {
                if (previousLanguage != null) {
                    I.Lang.set(previousLanguage);
                }
            }
        });
    }

    /** confirmIf runs its action on click and only closes when the action reports success. */
    @Test
    void confirmIfKeepsTheDialogOpenWhenItReturnsFalseAndClosesWhenItReturnsTrue() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = rootPane();
            AtomicInteger calls = new AtomicInteger();
            boolean[] allow = {false};
            ARXDialog dialog = new ARXDialog(root.getContentPane(), new JPanel()).title("Confirm").duration(0, 0)
                    .confirmIf("Apply", null, () -> {
                        calls.incrementAndGet();
                        return allow[0];
                    });
            try {
                dialog.show();
                assertTrue(dialog.isShowing());
                ARXButton confirm = findButton(dialog.content(), "Apply");
                assertNotNull(confirm, "the confirm button carries the requested label");

                confirm.doClick(0);
                assertEquals(1, calls.get());
                assertTrue(dialog.isShowing(), "a rejected confirmation must keep the dialog open");

                allow[0] = true;
                confirm.doClick(0);
                assertEquals(2, calls.get());
                assertFalse(dialog.isShowing(), "an accepted confirmation closes the dialog");
            } finally {
                dialog.closeImmediately();
            }
        });
    }

    /** Cancel closes the dialog without running the confirmation action. */
    @Test
    void cancelClosesWithoutRunningConfirmation() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = rootPane();
            AtomicInteger calls = new AtomicInteger();
            ARXDialog dialog = new ARXDialog(root.getContentPane(), new JPanel()).title("Confirm").duration(0, 0)
                    .confirmIf("Delete", null, () -> {
                        calls.incrementAndGet();
                        return true;
                    });
            try {
                dialog.show();
                assertTrue(dialog.isShowing());

                ARXButton cancel = findButton(dialog.content(), "Cancel");
                assertNotNull(cancel, "the Cancel button is shown");
                assertTrue(cancel.isVisible());

                cancel.doClick(0);
                assertEquals(0, calls.get(), "Cancel must not run the confirmation");
                assertFalse(dialog.isShowing());
            } finally {
                dialog.closeImmediately();
            }
        });
    }

    /** Escape closes a dialog through its root-pane binding unless the dialog disables Escape. */
    @Test
    void escapeClosesTheDialogUnlessDisabled() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = rootPane();
            ARXDialog dialog = new ARXDialog(root.getContentPane(), new JPanel()).title("Escape").duration(0, 0);
            try {
                dialog.show();
                assertTrue(dialog.isShowing());

                Object binding = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ESCAPE);
                assertNotNull(binding, "an open dialog binds Escape on its root pane");
                Action action = root.getActionMap().get(binding);
                assertNotNull(action);

                action.actionPerformed(new ActionEvent(root, ActionEvent.ACTION_PERFORMED, "escape"));
                assertFalse(dialog.isShowing(), "Escape closes the dialog");
            } finally {
                dialog.closeImmediately();
            }

            JRootPane otherRoot = rootPane();
            ARXDialog noEscape = new ARXDialog(otherRoot.getContentPane(), new JPanel()).title("No escape")
                    .duration(0, 0).closeOnEscape(false);
            try {
                noEscape.show();
                assertTrue(noEscape.isShowing());
                assertNull(otherRoot.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ESCAPE),
                        "Escape is left unbound when the dialog disables it");
            } finally {
                noEscape.closeImmediately();
            }
        });
    }

    /** A closed dialog refuses confirmation, and a closed dialog can be shown and confirmed again. */
    @Test
    void closedDialogIgnoresConfirmationAndCanBeReopened() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JRootPane root = rootPane();
            AtomicInteger calls = new AtomicInteger();
            ARXDialog dialog = new ARXDialog(root.getContentPane(), new JPanel()).title("Retry").duration(0, 0)
                    .confirmIf("Apply", null, () -> {
                        calls.incrementAndGet();
                        return true;
                    });
            try {
                dialog.acceptConfirmation();
                assertEquals(0, calls.get(), "a dialog which was never shown must not confirm");

                dialog.show();
                assertTrue(dialog.isShowing());
                ARXButton confirm = findButton(dialog.content(), "Apply");
                assertNotNull(confirm);
                confirm.doClick(0);
                assertEquals(1, calls.get());
                assertFalse(dialog.isShowing());

                dialog.acceptConfirmation();
                assertEquals(1, calls.get(), "confirmation after closing is ignored");

                dialog.show();
                assertTrue(dialog.isShowing(), "the dialog can be shown again");
                ARXButton reopened = findButton(dialog.content(), "Apply");
                assertNotNull(reopened);
                reopened.doClick(0);
                assertEquals(2, calls.get());
                assertFalse(dialog.isShowing());
            } finally {
                dialog.closeImmediately();
            }
        });
    }

    private static JRootPane rootPane() {
        JRootPane root = new JRootPane();
        root.setSize(600, 400);
        root.doLayout();
        return root;
    }

    private static ARXButton findButton(Container parent, String text) {
        for (Component child : parent.getComponents()) {
            if (child instanceof ARXButton button && text.equals(button.getText())) {
                return button;
            }
            if (child instanceof Container container) {
                ARXButton found = findButton(container, text);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
