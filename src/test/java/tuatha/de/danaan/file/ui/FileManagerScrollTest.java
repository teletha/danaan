/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.awt.GraphicsEnvironment;
import java.awt.Point;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import com.formdev.flatlaf.FlatLightLaf;

import laevatain.preference.Theme;
import tuatha.de.danaan.file.FileTabs;
import tuatha.de.danaan.setting.FileTabsSettings;

@EnabledOnOs(OS.WINDOWS)
class FileManagerScrollTest {

    @TempDir
    Path directory;

    private String previousDirectory;

    @BeforeEach
    void isolate() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "The file manager viewport needs a display");
        previousDirectory = System.getProperty("PreferenceDirectory");
        System.setProperty("PreferenceDirectory", directory.resolve("prefs").toString());
        edt(() -> {
            FlatLightLaf.setup();
            Theme.install();
            return null;
        });
        clearSavedTabs();
    }

    @AfterEach
    void restore() {
        clearSavedTabs();
        if (previousDirectory == null) {
            System.clearProperty("PreferenceDirectory");
        } else {
            System.setProperty("PreferenceDirectory", previousDirectory);
        }
    }

    @Test
    void returningToAFolderRestoresItsScrollOffset() throws Exception {
        Path first = folder("first", 80);
        Path second = folder("second", 60);

        var panel = open(first);
        JScrollPane scroll = field(panel, "listScroll");
        FileTabs tabs = field(panel, "tabs");
        Point offset = new Point(0, 420);
        edt(() -> {
            scroll.getViewport().setViewPosition(offset);
            return null;
        });

        edt(() -> {
            tabs.navigate(second);
            return null;
        });
        awaitEntries(panel, 60);
        assertEquals(new Point(0, 0), edt(() -> scroll.getViewport().getViewPosition()));

        edt(() -> {
            assertTrue(tabs.back());
            return null;
        });
        awaitEntries(panel, 80);
        assertEquals(offset, edt(() -> scroll.getViewport().getViewPosition()));
    }

    @Test
    void anEmptyFolderBetweenVisitsDoesNotDiscardTheOffset() throws Exception {
        Path first = folder("first", 80);
        Path empty = Files.createDirectory(directory.resolve("empty"));

        var panel = open(first);
        JScrollPane scroll = field(panel, "listScroll");
        FileTabs tabs = field(panel, "tabs");
        Point offset = new Point(0, 540);
        edt(() -> {
            scroll.getViewport().setViewPosition(offset);
            return null;
        });

        edt(() -> {
            tabs.navigate(empty);
            return null;
        });
        awaitEntries(panel, 0);
        edt(() -> {
            tabs.navigate(first);
            return null;
        });
        awaitEntries(panel, 80);
        assertEquals(offset, edt(() -> scroll.getViewport().getViewPosition()));
    }

    private FileManagerPanel open(Path folder) throws Exception {
        var panel = edt(() -> {
            FileManagerPanel created = new FileManagerPanel(new FileManagerPanel.Listener() {
                @Override
                public void openMedia(List<Path> paths, int start) {
                }
            });
            created.setSize(900, 600);
            created.doLayout();
            return created;
        });
        JScrollPane scroll = field(panel, "listScroll");
        edt(() -> {
            scroll.doLayout();
            scroll.getViewport().doLayout();
            return null;
        });
        FileTabs tabs = field(panel, "tabs");
        edt(() -> {
            tabs.add(folder);
            return null;
        });
        awaitEntries(panel, folder.toFile().list().length);
        return panel;
    }

    private Path folder(String name, int files) throws Exception {
        Path folder = Files.createDirectories(directory.resolve(name));
        for (int i = 0; i < files; i++) {
            Files.writeString(folder.resolve("file-" + i + ".txt"), "x");
        }
        return folder;
    }

    private static void awaitEntries(FileManagerPanel panel, int expected) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (edt(() -> ((List<?>) field(panel, "entries")).size()) == expected) {
                // Let the deferred scroll restoration run before observing the viewport.
                edt(() -> null);
                return;
            }
            Thread.sleep(20);
        }
        fail("Expected " + expected + " listed entries");
    }

    private static void clearSavedTabs() {
        FileTabsSettings settings = FileTabsSettings.get();
        settings.tabs.set("");
        settings.selected.set(0);
    }

    @SuppressWarnings("unchecked")
    private static <T> T field(Object target, String name) {
        try {
            var field = target.getClass().getDeclaredField(name);
            field.setAccessible(true);
            return (T) field.get(target);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static <T> T edt(Callable<T> task) throws Exception {
        var future = new FutureTask<>(task);
        SwingUtilities.invokeAndWait(future);
        return future.get();
    }
}
