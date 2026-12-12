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

import java.awt.Component;
import java.awt.Container;
import java.awt.Insets;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JProgressBar;
import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.formdev.flatlaf.FlatLightLaf;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import laevatain.preference.Theme;
import laevatain.task.Task;

class ARXToastTest {

    private javax.swing.LookAndFeel previous;

    private Object previousPadding;

    @BeforeEach
    void installLookAndFeel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            previous = UIManager.getLookAndFeel();
            previousPadding = UIManager.get(Theme.Key.BUTTON_PADDING);
            FlatLightLaf.setup();
            UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(6, 12, 6, 12));
        });
    }

    @AfterEach
    void restoreLookAndFeel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            UIManager.put(Theme.Key.BUTTON_PADDING, previousPadding);
            try {
                UIManager.setLookAndFeel(previous);
            } catch (Exception ignored) {
                // Keep the test environment as it was found.
            }
        });
    }

    @Test
    void completionSurvivesTheLastProgressEventAndReopening() throws Exception {
        JRootPane root = new JRootPane();
        Task<Void> task = Task.run("Delete", context -> {});
        AtomicReference<ARXToast> shown = new AtomicReference<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                root.setSize(600, 400);
                root.doLayout();
                ARXToast toast = new ARXToast(root.getContentPane()).display(ARXToast.Display.WINDOW);
                shown.set(toast);
                toast.show(task);
                task.run();
            });
            SwingUtilities.invokeAndWait(() -> {
                assertCompleted(root);
                shown.get().show(task);
                assertCompleted(root);
            });
        } finally {
            if (shown.get() != null) {
                SwingUtilities.invokeAndWait(shown.get()::close);
            }
        }
    }

    private static void assertCompleted(JRootPane root) {
        JProgressBar bar = find(root.getLayeredPane(), JProgressBar.class);
        assertFalse(bar.isIndeterminate());
        assertEquals(100, bar.getValue());
        assertFalse(find(root.getLayeredPane(), ARXButton.class).isEnabled());
    }

    private static <T extends Component> T find(Container parent, Class<T> type) {
        for (Component child : parent.getComponents()) {
            if (type.isInstance(child)) {
                return type.cast(child);
            }
            if (child instanceof Container container) {
                T found = find(container, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }
}
