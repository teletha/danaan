/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import com.formdev.flatlaf.FlatLightLaf;

import tuatha.de.danaan.setting.ConsoleSettings;
import tuatha.de.danaan.terminal.ui.ConsolePanel;

class ConsolePanelTest {

    @Test
    void flushDoesNotEraseSavedTabsBeforeTheyAreRestored() throws Exception {
        ConsoleSettings settings = ConsoleSettings.get();
        String originalTabs = settings.tabs.get();
        boolean originalInitialized = settings.initialized.get();
        String saved = Path.of("D", "saved") + "\tfalse\t\n";
        try {
            settings.tabs.set(saved);
            settings.initialized.set(true);
            com.formdev.flatlaf.FlatLightLaf.setup();
            laevatain.preference.Theme.install();

            ConsolePanel panel = new ConsolePanel(() -> Path.of(System.getProperty("user.home")));
            Field restored = ConsolePanel.class.getDeclaredField("restored");
            restored.setAccessible(true);
            restored.setBoolean(panel, false);

            panel.flushState();

            assertEquals(saved, settings.tabs.get());
        } finally {
            settings.tabs.set(originalTabs);
            settings.initialized.set(originalInitialized);
        }
    }

    @Test
    @EnabledOnOs(OS.WINDOWS)
    @EnabledIfSystemProperty(named = "danaan.test.terminal", matches = "true")
    void pendingProcessLookupLeavesTheEventThreadFree(@TempDir Path directory) throws Exception {
        Field status = TerminalSurface.class.getDeclaredField("PROCESS_STATUS");
        status.setAccessible(true);
        CountDownLatch release = new CountDownLatch(1);
        ((Executor) status.get(null)).execute(() -> {
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        AtomicReference<TerminalSurface> surface = new AtomicReference<>();
        CompletableFuture<Void> requested = new CompletableFuture<>();
        CompletableFuture<Boolean> updatedOnEdt = new CompletableFuture<>();
        try {
            SwingUtilities.invokeLater(() -> {
                TerminalSurface terminal = new TerminalSurface(directory);
                surface.set(terminal);
                terminal.onOpenCodeStatus(running -> updatedOnEdt.complete(SwingUtilities.isEventDispatchThread()));
                terminal.pollOpenCode();
                requested.complete(null);
            });
            requested.get(5, TimeUnit.SECONDS);
            CompletableFuture<Boolean> responsive = new CompletableFuture<>();
            SwingUtilities.invokeLater(() -> responsive.complete(!updatedOnEdt.isDone()));
            assertTrue(responsive.get(5, TimeUnit.SECONDS), "the event thread runs while the lookup is queued");
            release.countDown();
            assertTrue(updatedOnEdt.get(5, TimeUnit.SECONDS), "the result is applied on the event thread");
        } finally {
            release.countDown();
            if (surface.get() != null) {
                SwingUtilities.invokeAndWait(surface.get()::close);
                surface.get().termination().get(5, TimeUnit.SECONDS);
            }
        }
    }

    @Test
    void unreadFallbackDoesNotMarkUnrelatedOpencodeTabs(@TempDir Path root) throws Exception {
        FlatLightLaf.setup();
        laevatain.preference.Theme.install();
        Path first = Files.createDirectories(root.resolve("first"));
        Path second = Files.createDirectories(root.resolve("second"));

        List<Boolean> unread = new CopyOnWriteArrayList<>();
        AtomicReference<Object[]> handles = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                ConsolePanel panel = new ConsolePanel(() -> first);
                Method addTab = ConsolePanel.class.getDeclaredMethod("addTab", Path.class);
                addTab.setAccessible(true);
                Object tabA = addTab.invoke(panel, first);
                Object tabB = addTab.invoke(panel, second);
                Field opencode = tabA.getClass().getDeclaredField("opencode");
                opencode.setAccessible(true);
                opencode.setBoolean(tabA, true);
                opencode.setBoolean(tabB, true);
                panel.onUnreadChanged(unread::add);
                Method notification = ConsolePanel.class.getDeclaredMethod("notificationUnread", tabA.getClass(),
                        String.class);
                notification.setAccessible(true);
                handles.set(new Object[] {panel, notification, tabA, tabB, opencode});
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });

        // opencode broadcasts the same notification to every terminal: with two opencode tabs a
        // title which cannot be tied to a directory must not mark the receiving tab.
        Object[] state = handles.get();
        SwingUtilities.invokeAndWait(() -> {
            try {
                ((Method) state[1]).invoke(state[0], state[2], "");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        assertEquals(List.of(false), unread);

        // When the receiver is the only opencode tab there is no ambiguity.
        SwingUtilities.invokeAndWait(() -> {
            try {
                ((Field) state[4]).setBoolean(state[3], false);
                ((Method) state[1]).invoke(state[0], state[2], "");
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
        assertEquals(List.of(false, true), unread);
    }
}
