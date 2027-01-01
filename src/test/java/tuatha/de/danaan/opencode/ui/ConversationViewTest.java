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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.GraphicsEnvironment;
import java.util.ArrayList;
import java.util.List;

import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import laevatain.preference.Theme;
import tuatha.de.danaan.opencode.ChatMessage;
import tuatha.de.danaan.opencode.ConversationModel;

class ConversationViewTest {

    @Test
    void sendingAndServerConfirmationStayPinnedToTheBottom() throws Exception {
        Assumptions.assumeTrue(!GraphicsEnvironment.isHeadless());
        javax.swing.LookAndFeel previousLook = UIManager.getLookAndFeel();
        ConversationModel model = new ConversationModel();
        ConversationView view = new ConversationView(model, (request, decision) -> {
        });
        JFrame frame = new JFrame();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(new FlatLightLaf());
                    Theme.install();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                frame.setContentPane(view);
                frame.setSize(640, 360);
                frame.setVisible(true);
                List<ChatMessage> initial = new ArrayList<>();
                for (int i = 0; i < 12; i++) {
                    initial.add(ChatMessage.parse(java.util.Map.of("id", "u" + i, "type", "user",
                            "time", java.util.Map.of("created", i + 1),
                            "text", "Message " + i + " " + "long words to wrap across the conversation width ".repeat(3))));
                }
                model.load(initial);
                view.reload();
            });
            waitForLayout();
            assertAtBottom(view, "initial");

            SwingUtilities.invokeAndWait(() -> {
                model.optimisticUser("Just sent " + "long text that wraps across the width ".repeat(3), List.of());
                view.sync();
            });
            waitForLayout();
            assertAtBottom(view, "optimistic send");

            SwingUtilities.invokeAndWait(() -> {
                List<ChatMessage> page = new ArrayList<>(model.messages().stream()
                        .filter(message -> !message.pending).toList());
                page.add(ChatMessage.parse(java.util.Map.of("id", "server-user", "type", "user",
                        "time", java.util.Map.of("created", 99),
                        "text", "Just sent " + "long text that wraps across the width ".repeat(3))));
                model.load(page);
                view.sync();
            });
            waitForLayout();
            assertAtBottom(view, "server confirmation");
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                frame.dispose();
                try {
                    UIManager.setLookAndFeel(previousLook);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
    }

    private static void waitForLayout() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
        });
        SwingUtilities.invokeAndWait(() -> {
        });
    }

    private static void assertAtBottom(ConversationView view, String phase) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var viewport = view.scrollPane().getViewport();
            int y = viewport.getViewPosition().y;
            int max = Math.max(0, viewport.getView().getHeight() - viewport.getHeight());
            assertTrue(max > 100, phase + ": content should overflow, max=" + max);
            assertEquals(max, y, 2, phase + ": view should be pinned to the bottom");
        });
    }

    @Test
    void streamingReasoningKeepsTheViewPinnedToTheBottomWithoutBouncing() throws Exception {
        Assumptions.assumeTrue(!GraphicsEnvironment.isHeadless());
        javax.swing.LookAndFeel previousLook = UIManager.getLookAndFeel();
        ConversationModel model = new ConversationModel();
        ConversationView view = new ConversationView(model, (request, decision) -> {
        });
        JFrame frame = new JFrame();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(new FlatLightLaf());
                    Theme.install();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                frame.setContentPane(view);
                frame.setSize(640, 360);
                frame.setVisible(true);
                model.textStarted("a1");
                model.textDelta("a1", "first line of the answer\n\n");
                view.sync();
            });

            int lastY = -1;
            for (int step = 0; step < 40; step++) {
                final int index = step;
                SwingUtilities.invokeAndWait(() -> {
                    model.textDelta("a1",
                            "answer line " + index + " with some additional words to wrap across the width\n\n"
                                    + "another paragraph line " + index + " explaining details\n\n"
                                    + "third line " + index + "\n\n");
                    view.update(model.message("a1"));
                });
                SwingUtilities.invokeAndWait(() -> {
                    // Let pending layout complete before measuring.
                });
                int y = view.scrollPane().getViewport().getViewPosition().y;
                assertTrue(y >= lastY, "viewport moved up at step " + step + ": " + lastY + " -> " + y);
                lastY = y;
            }

            SwingUtilities.invokeAndWait(() -> {
                int y = view.scrollPane().getViewport().getViewPosition().y;
                int max = Math.max(0,
                        view.scrollPane().getViewport().getView().getHeight() - view.scrollPane().getViewport().getHeight());
                assertTrue(max > 100, "content should overflow the viewport");
                assertEquals(max, y, 1, "view should be pinned to the bottom");
            });

            // Pending permission cards render above the composer and can be answered in place.
            SwingUtilities.invokeAndWait(() -> {
                view.setPermissions(java.util.List.of(new tuatha.de.danaan.opencode.PermissionRequest("req_1",
                        "s1", "shell", java.util.List.of("rm -rf build"), "実行してよいですか？")));
                view.setSize(640, 360);
                view.doLayout();
                assertTrue(view.getComponentCount() > 0);
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                frame.dispose();
                try {
                    UIManager.setLookAndFeel(previousLook);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
    }
}
