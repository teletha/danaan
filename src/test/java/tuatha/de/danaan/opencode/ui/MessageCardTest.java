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
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import java.awt.event.MouseListener;

import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import laevatain.preference.Theme;
import tuatha.de.danaan.opencode.ChatMessage;
import tuatha.de.danaan.opencode.ConversationModel;

class MessageCardTest {

    @Test
    void spinnerShowsOnlyWhileStreaming() throws Exception {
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
                    ConversationModel model = new ConversationModel();
                    model.reasoningStarted("m1");
                    model.reasoningEnded("m1", "thinking");
                    model.toolInputStarted("m1", "t1", "shell");
                    model.toolCalled("m1", "t1", null);
                    model.toolSuccess("m1", "t1", "ok");
                    model.textStarted("m1");
                    model.textDelta("m1", "answer");
                    ChatMessage message = model.message("m1");
                    message.agent = "Build";
                    MessageCard card = new MessageCard(List.of(message));
                    JLabel spinner = (JLabel) field(card, "activitySpinner");
                    JLabel summary = (JLabel) field(card, "activitySummary");
                    assertTrue(spinner.isVisible(), "spinner must show while the assistant is streaming");
                    assertFalse(summary.getText().startsWith("+"), "streaming summary must not show the expand marker");
                    assertTrue(summary.getText().contains("command"), "summary was: [" + summary.getText() + "]");

                    model.markFinished();
                    card.update(List.of(model.message("m1")));
                    assertFalse(spinner.isVisible(), "spinner must disappear once the turn finished");
                    assertTrue(summary.getText().startsWith("+ "), "finished summary shows the expand marker");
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
    void backgroundShellNoticeStartsCollapsedAndExpandsItsDetails() throws Exception {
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
                    String command = "first line\nsecond line";
                    String output = "command output";
                    ChatMessage message = ChatMessage.parse(Map.of("id", "s1", "type", "synthetic",
                            "time", Map.of("created", 1), "text",
                            "<background-result kind=\"shell\" id=\"sh_1\" state=\"completed\" command=\"" + command
                                    + "\">\n" + output + "\n</background-result>"));
                    MessageCard card = new MessageCard(List.of(message));
                    Object view = card.getComponent(0);
                    JPanel detail = (JPanel) field(view, "detail");
                    JLabel toggle = (JLabel) field(view, "toggle");
                    JTextArea commandArea = (JTextArea) field(view, "commandArea");
                    JTextArea outputArea = (JTextArea) field(view, "outputArea");
                    assertFalse(detail.isVisible());
                    assertEquals("▶ 詳細", toggle.getText());
                    assertEquals(command, commandArea.getText());
                    assertEquals(output, outputArea.getText());

                    Method toggleMethod = view.getClass().getDeclaredMethod("toggle");
                    toggleMethod.setAccessible(true);
                    toggleMethod.invoke(view);
                    assertTrue(detail.isVisible());
                    assertEquals("▼ 詳細", toggle.getText());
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
    void longSystemNoticeIsCollapsedUntilClicked() throws Exception {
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
                    Map<String, Object> raw = new HashMap<>();
                    raw.put("id", "sys1");
                    raw.put("type", "system");
                    raw.put("text", "Code Mode catalog updated. This catalog replaces the previous one:\n\n# Code Mode\n\n"
                            + "Everything below and `search` is a JS API for `execute`, not a direct tool.");
                    ChatMessage message = ChatMessage.parse(raw);
                    MessageCard card = new MessageCard(List.of(message));
                    JLabel summary = (JLabel) field(card, "noticeSummary");
                    JPanel details = (JPanel) field(card, "noticeDetails");
                    assertTrue(summary.getText().startsWith("▶ システムメッセージ: Code Mode catalog updated"));
                    assertFalse(details.isVisible(), "long system message body is collapsed by default");

                    ((MouseListener) summary.getMouseListeners()[0]).mouseClicked(null);
                    assertTrue(summary.getText().startsWith("▼ システムメッセージ: Code Mode catalog updated"));
                    assertTrue(details.isVisible(), "clicking expands the system message body");

                    ((MouseListener) summary.getMouseListeners()[0]).mouseClicked(null);
                    assertFalse(details.isVisible(), "clicking again collapses the system message body");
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
