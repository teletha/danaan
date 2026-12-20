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

import java.awt.Dimension;
import java.awt.Insets;
import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import kiss.Variable;
import laevatain.preference.Theme;

class ARXTextFieldTest {

    @Test
    void liveTextUpdatesFromAnotherThreadAreAppliedOnTheEventDispatchThread() throws Exception {
        CountDownLatch updated = new CountDownLatch(1);
        List<Boolean> onEdt = new CopyOnWriteArrayList<>();
        ARXTextField[] holder = new ARXTextField[1];
        Variable<String> caption = Variable.of("Initial");

        SwingUtilities.invokeAndWait(() -> {
            holder[0] = new ARXTextField(caption);
            assertEquals("Initial", holder[0].getText());
            holder[0].onDocumentChange(() -> {
                onEdt.add(SwingUtilities.isEventDispatchThread());
                updated.countDown();
            });
        });

        CompletableFuture.runAsync(() -> caption.set("Updated")).join();
        assertTrue(updated.await(5, TimeUnit.SECONDS), "a live update from another thread should reach the field");
        assertFalse(onEdt.isEmpty());
        assertTrue(onEdt.stream().allMatch(Boolean::booleanValue), "document updates must run on the EDT");

        SwingUtilities.invokeAndWait(() -> {
            ARXTextField field = holder[0];
            assertEquals("Updated", field.getText());
            field.bindText(null);
            assertEquals("", field.getText());
            caption.set("Ignored");
            assertEquals("", field.getText());
        });
    }

    @Test
    void editableFalseStillAcceptsProgrammaticAndLiveText() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> live = Variable.of("Before");
            ARXTextField field = new ARXTextField(8).editable(false).bindText(live);
            assertFalse(field.isEditable());
            assertEquals("Before", field.getText());

            field.text("Programmatic");
            assertEquals("Programmatic", field.getText());

            live.set("Live");
            assertEquals("Live", field.getText());

            assertSame(field, field.editable(true));
            assertTrue(field.isEditable());
        });
    }

    @Test
    void actionHelpersRunOnPostedActionAndReturnTheSameField() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXTextField field = new ARXTextField("value");
            List<String> calls = new ArrayList<>();
            List<ActionEvent> events = new ArrayList<>();

            assertSame(field, field.onAction(() -> calls.add("run")).onAction(events::add));
            field.postActionEvent();

            assertEquals(List.of("run"), calls);
            assertEquals(1, events.size());
            assertSame(field, events.get(0).getSource());
        });
    }

    @Test
    void preferredAndMinimumHeightsFollowButtonHeightUnlessExplicitlySized() throws Exception {
        var previousLaf = UIManager.getLookAndFeel();
        Map<String, Object> previousDefaults = new LinkedHashMap<>();
        try {
            SwingUtilities.invokeAndWait(() -> {
                FlatLightLaf.setup();
                previousDefaults.put(Theme.Key.BUTTON_PADDING,
                        UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(7, 6, 7, 6)));

                ARXTextField field = new ARXTextField("text");
                int buttonHeight = Theme.buttonHeight(field.getFont());
                assertEquals(buttonHeight, field.getPreferredSize().height);
                assertEquals(buttonHeight, field.getMinimumSize().height);

                field.setPreferredSize(new Dimension(140, 44));
                field.setMinimumSize(new Dimension(80, 30));
                assertEquals(new Dimension(140, 44), field.getPreferredSize());
                assertEquals(new Dimension(80, 30), field.getMinimumSize());
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                previousDefaults.forEach(UIManager::put);
                try {
                    UIManager.setLookAndFeel(previousLaf);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
    }
}
