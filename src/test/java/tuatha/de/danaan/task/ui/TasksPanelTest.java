/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License").
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.task.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.Insets;
import java.util.List;

import javax.swing.JLabel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.util.UIScale;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import laevatain.preference.Theme;
import laevatain.task.Task;
import laevatain.task.TaskGroup;
import laevatain.task.TaskRegistry;
import tuatha.de.danaan.task.ui.TasksPanel;

class TasksPanelTest {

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
    void buildsTheEmptyView() throws Exception {
        SwingUtilities.invokeAndWait(() -> assertNotNull(new TasksPanel()));
    }

    @Test
    void laysOutOrderedChildLinesUnderTheGroupProgressBar() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            TaskGroup group = TaskGroup.of("Collection");
            Task<?> search = group.add(Task.run("Search", context -> {}));
            Task<?> download = group.add(Task.run("Download", context -> {}));
            Task<?> sync = Task.run("Git sync", context -> {});
            group.setTitle("Current phase");
            group.setProgress(1, 3, "Collection progress");
            search.setProgress(1, 3, "Searching");
            sync.setProgress(1, 2, "Syncing");
            TaskRegistry registry = TaskRegistry.global();
            List<Task<?>> tasks = List.of(group, search, download, sync);
            tasks.forEach(registry::add);
            try {
                TasksPanel view = new TasksPanel();
                view.setSize(UIScale.scale(1050), 600);
                layoutTree(view);

                Container card = row(view, "Collection");
                Container first = row(view, "Search");
                Container second = row(view, "Download");
                Container standalone = row(view, "Git sync");
                assertSame(first.getParent(), second.getParent());
                assertTrue(SwingUtilities.isDescendingFrom(first, card));
                assertFalse(SwingUtilities.isDescendingFrom(standalone, card));
                assertEquals(1, first.getComponentCount(), "a child occupies one line");
                assertSame(label(first, "Search").getParent(), label(first, "Searching").getParent());
                assertTrue(label(first, "Searching").isVisible());
                assertFalse(label(card, "Collection progress").isVisible());
                assertTrue(label(standalone, "Syncing").isVisible());
                Container childLine = label(first, "Search").getParent();
                Component cancel = childLine.getComponent(childLine.getComponentCount() - 1);
                assertEquals(first.getWidth(), SwingUtilities.convertPoint(cancel, cancel.getWidth(), 0, first).x,
                        "the child action meets the right edge of its row");

                JProgressBar bar = progressBar(card);
                assertNotNull(bar);
                assertTrue(SwingUtilities.convertPoint(first, 0, 0, card).y >= bar.getY() + bar.getHeight());
                assertTrue(first.getY() < second.getY(), "children follow phase order");
                assertEquals(50, progressBar(standalone).getValue());
                int wideWidth = card.getWidth();
                assertTrue(wideWidth > 0 && wideWidth <= UIScale.scale(680));
                int left = SwingUtilities.convertPoint(card, 0, 0, view).x;

                view.setSize(UIScale.scale(460), 600);
                layoutTree(view);
                assertEquals(left, SwingUtilities.convertPoint(card, 0, 0, view).x);
                assertTrue(card.getWidth() < wideWidth);
            } finally {
                tasks.forEach(registry::remove);
            }
        });
    }

    private static void layoutTree(Container parent) {
        parent.doLayout();
        for (Component child : parent.getComponents()) {
            if (child instanceof Container container) {
                layoutTree(container);
            }
        }
    }

    private static Container row(Container view, String title) {
        return label(view, title).getParent().getParent();
    }

    private static JLabel label(Container parent, String text) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JLabel label && text.equals(label.getText())) {
                return label;
            }
            if (child instanceof Container container) {
                JLabel match = label(container, text);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }

    private static JProgressBar progressBar(Container card) {
        for (Component child : card.getComponents()) {
            if (child instanceof JProgressBar bar) {
                return bar;
            }
        }
        return null;
    }
}
