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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Container;
import java.awt.event.MouseEvent;

import javax.swing.JTextArea;
import javax.swing.JTextPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import laevatain.preference.Theme;

class MarkdownViewTest {

    private static final String SAMPLE = """
            # Heading

            A paragraph with **bold**, *italic*, `inline code`, ~~strike~~ and [a link](https://example.com).

            - first
            - second
              - nested

            1. one
            2. two

            > quoted text

            ```java
            int answer = 42;
            ```

            | Name | Value |
            |------|-------|
            | a    | 1     |

            ---
            """;

    private static <T> void onEdt(ThrowingRunnable runnable) throws Exception {
        javax.swing.LookAndFeel previous = UIManager.getLookAndFeel();
        SwingUtilities.invokeAndWait(() -> {
            try {
                UIManager.setLookAndFeel(new FlatLightLaf());
                Theme.install();
                runnable.run();
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
        SwingUtilities.invokeAndWait(() -> {
            try {
                UIManager.setLookAndFeel(previous);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        });
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }

    private static int count(Container container, Class<?> type) {
        int count = 0;
        for (Component component : container.getComponents()) {
            if (type.isInstance(component)) {
                count++;
            }
            if (component instanceof Container nested) {
                count += count(nested, type);
            }
        }
        return count;
    }

    @Test
    void rendersMarkdownBlocksIntoComponents() throws Exception {
        onEdt(() -> {
            MarkdownView view = new MarkdownView();
            view.setMarkdown(SAMPLE);
            view.setSize(640, 400);
            view.doLayout();
            assertTrue(view.getComponentCount() > 0);
            assertTrue(count(view, JTextPane.class) > 0, "expected flow text panes");
            assertTrue(count(view, JTextArea.class) >= 1, "expected a code block text area");
        });
    }

    @Test
    void reusesTheFlowPaneWhileTextStreams() throws Exception {
        onEdt(() -> {
            MarkdownView view = new MarkdownView();
            view.setMarkdown("hello");
            Component first = view.getComponent(0);
            assertTrue(first instanceof JTextPane);
            view.setMarkdown("hello world\n\n**more**");
            assertSame(first, view.getComponent(0));
            assertTrue(((JTextPane) first).getText().contains("hello world"));
            assertTrue(((JTextPane) first).getText().contains("more"));
        });
    }

    @Test
    void reusesTheCodeBoxWhileCodeStreams() throws Exception {
        onEdt(() -> {
            MarkdownView view = new MarkdownView();
            view.setMarkdown("```java\nint a = 1;\n```");
            Component first = view.getComponent(0);
            view.setMarkdown("```java\nint a = 2;\n```");
            assertSame(first, view.getComponent(0));
            JTextArea area = find(view, JTextArea.class);
            assertTrue(area != null);
            assertEquals("int a = 2;", area.getText());
        });
    }

    @Test
    void rebuildsWhenTheBlockStructureChanges() throws Exception {
        onEdt(() -> {
            MarkdownView view = new MarkdownView();
            view.setMarkdown("plain text");
            Component flow = view.getComponent(0);
            view.setMarkdown("```\ncode\n```");
            assertTrue(flow != view.getComponent(0));
        });
    }

    @Test
    void earlierFlowPanesHandleMouseMovementAfterLaterPanesAreBuilt() throws Exception {
        onEdt(() -> {
            MarkdownView view = new MarkdownView();
            view.setMarkdown("first paragraph\n\n```\ncode\n```\n\nsecond paragraph");
            view.setSize(640, 400);
            view.doLayout();
            JTextPane first = find(view, JTextPane.class);
            assertTrue(first != null);
            // The flow is flushed when the code block starts; hovering the old pane used to
            // dereference the cleared current-pane field.
            first.dispatchEvent(new MouseEvent(first, MouseEvent.MOUSE_MOVED, System.currentTimeMillis(), 0, 5, 5, 0, false));
            first.dispatchEvent(new MouseEvent(first, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), 0, 5, 5, 1, false));
        });
    }

    private static <T> T find(Container container, Class<T> type) {
        for (Component component : container.getComponents()) {
            if (type.isInstance(component)) {
                return type.cast(component);
            }
            if (component instanceof Container nested) {
                T found = find(nested, type);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    @Test
    void clearsAndSkipsUnchangedMarkdown() throws Exception {
        onEdt(() -> {
            MarkdownView view = new MarkdownView();
            view.setMarkdown("hello");
            Component first = view.getComponent(0);
            view.setMarkdown("hello");
            assertSame(first, view.getComponent(0));
            view.setMarkdown("");
            assertEquals(0, view.getComponentCount());
            view.setMarkdown(null);
            assertEquals(0, view.getComponentCount());
        });
    }
}
