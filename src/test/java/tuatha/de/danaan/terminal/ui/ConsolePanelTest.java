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
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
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
}
