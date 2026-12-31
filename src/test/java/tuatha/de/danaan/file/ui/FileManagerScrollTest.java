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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Container;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.KeyboardFocusManager;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.KeyEvent;
import java.awt.event.MouseEvent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import com.formdev.flatlaf.FlatLightLaf;

import laevatain.component.ARXToast;
import laevatain.preference.Theme;
import laevatain.task.Task;
import tuatha.de.danaan.file.FileBrowser.Entry;
import tuatha.de.danaan.file.FileTabs;
import tuatha.de.danaan.file.ui.FileManagerPanel.FileList;
import tuatha.de.danaan.setting.FileSettings;
import tuatha.de.danaan.setting.FileTabsSettings;

@EnabledOnOs(OS.WINDOWS)
class FileManagerScrollTest {

    @TempDir
    Path directory;

    private String previousDirectory;

    @BeforeEach
    void isolate() throws Exception {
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

    @Test
    void navigationShortcutWorksInAnEmptyFolder() throws Exception {
        assumeTrue(!GraphicsEnvironment.isHeadless());
        Path parent = Files.createDirectories(directory.resolve("parent"));
        Files.writeString(parent.resolve("file.txt"), "x");
        Path empty = Files.createDirectories(parent.resolve("empty"));

        var panel = open(parent);
        JFrame frame = new JFrame();
        JButton outside = new JButton("outside");
        try {
            edt(() -> {
                frame.setContentPane(panel);
                frame.add(outside, java.awt.BorderLayout.SOUTH);
                frame.setSize(900, 600);
                frame.setVisible(true);
                return null;
            });
            for (int attempt = 0; attempt < 50; attempt++) {
                boolean focused = edt(() -> {
                    JTable table = field(panel, "table");
                    table.requestFocusInWindow();
                    return table.isFocusOwner();
                });
                if (focused) {
                    break;
                }
                Thread.sleep(100);
            }
            edt(() -> {
                FileTabs tabs = field(panel, "tabs");
                tabs.navigate(empty);
                return null;
            });
            awaitEntries(panel, 0);
            Component emptyView = edt(() -> {
                JScrollPane scroll = field(panel, "listScroll");
                return scroll.getViewport().getView();
            });
            assertSame(emptyView,
                    edt(() -> KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner()));
            edt(() -> {
                outside.requestFocusInWindow();
                emptyView.dispatchEvent(new MouseEvent(emptyView, MouseEvent.MOUSE_PRESSED, System.currentTimeMillis(), 0,
                        20, 250, 1, false, MouseEvent.BUTTON1));
                return null;
            });
            for (int attempt = 0; attempt < 50; attempt++) {
                Component owner = edt(() -> KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner());
                if (owner == emptyView) {
                    break;
                }
                if (attempt == 49) {
                    assertSame(emptyView, owner);
                }
                Thread.sleep(100);
            }
            edt(() -> {
                emptyView.dispatchEvent(new KeyEvent(emptyView, KeyEvent.KEY_PRESSED, System.currentTimeMillis(), 0,
                        KeyEvent.VK_A, 'a'));
                return null;
            });
            awaitEntries(panel, 2);
            assertEquals(parent, edt(() -> {
                FileTabs tabs = field(panel, "tabs");
                return tabs.active().current().path();
            }));
        } finally {
            edt(() -> {
                frame.dispose();
                return null;
            });
        }
    }

    @Test
    void sizeColumnSortsByBytesInsteadOfFormattedText() throws Exception {
        Path folder = Files.createDirectories(directory.resolve("sizes"));
        Files.writeString(folder.resolve("small.txt"), "x".repeat(900));
        Files.writeString(folder.resolve("large.txt"), "x".repeat(1000));

        var panel = open(folder);
        JTable table = field(panel, "table");
        edt(() -> {
            table.getRowSorter().toggleSortOrder(2);
            return null;
        });
        // Numerically 900 comes before 1000 even though the formatted labels sort the other way as text.
        assertEquals(List.of("small.txt", "large.txt"),
                edt(() -> List.of(table.getValueAt(0, 1).toString(), table.getValueAt(1, 1).toString())));
    }

    @Test
    void changesOutsideTheFileManagerRefreshTheVisibleListing() throws Exception {
        Path folder = folder("watched", 60);
        var panel = open(folder);
        JTable table = field(panel, "table");
        JScrollPane scroll = field(panel, "listScroll");
        Point offset = new Point(0, 300);
        edt(() -> {
            panel.monitorChanges(true);
            table.setRowSelectionInterval(0, 0);
            scroll.getViewport().setViewPosition(offset);
            return null;
        });
        try {
            Path added = Files.writeString(folder.resolve("added.txt"), "x");
            awaitEntries(panel, 61);
            assertEquals(1, edt(table::getSelectedRow));
            assertEquals(offset, edt(() -> scroll.getViewport().getViewPosition()));

            Files.writeString(added, "longer");
            awaitListing(panel, entries -> entries.stream().anyMatch(entry -> entry.path().equals(added) && entry.size() == 6),
                    "Expected the changed file size");

            Path renamed = Files.move(added, folder.resolve("renamed.txt"));
            awaitListing(panel, entries -> entries.stream().anyMatch(entry -> entry.path().equals(renamed))
                    && entries.stream().noneMatch(entry -> entry.path().equals(added)), "Expected the renamed file");

            Files.delete(renamed);
            awaitEntries(panel, 60);
            assertEquals(0, edt(table::getSelectedRow));
        } finally {
            edt(() -> {
                panel.monitorChanges(false);
                return null;
            });
        }
    }

    @Test
    void deletingTheFocusedEntryFocusesTheNextOneOrThePreviousAtTheEnd() throws Exception {
        Path folder = Files.createDirectories(directory.resolve("deleting"));
        for (String name : List.of("a.txt", "b.txt", "c.txt")) {
            Files.writeString(folder.resolve(name), "x");
        }
        var panel = open(folder);
        JTable table = field(panel, "table");
        edt(() -> {
            panel.monitorChanges(true);
            table.setRowSelectionInterval(1, 1);
            return null;
        });
        try {
            Files.delete(folder.resolve("b.txt"));
            awaitEntries(panel, 2);
            // The entry which slid into the deleted row takes the focus.
            assertEquals(1, edt(table::getSelectedRow));
            assertEquals("c.txt", edt(() -> table.getValueAt(1, 1).toString()));

            Files.delete(folder.resolve("c.txt"));
            awaitEntries(panel, 1);
            // At the end of the list there is no next entry, so the previous one is focused.
            assertEquals(0, edt(table::getSelectedRow));
            assertEquals("a.txt", edt(() -> table.getValueAt(0, 1).toString()));
        } finally {
            edt(() -> {
                panel.monitorChanges(false);
                return null;
            });
        }
    }

    @Test
    void folderActivationFollowsTheClickPreference() throws Exception {
        Path parent = Files.createDirectories(directory.resolve("activation"));
        Files.writeString(parent.resolve("file.txt"), "x");
        Path child = Files.createDirectories(parent.resolve("child"));
        Files.writeString(child.resolve("nested.txt"), "x");

        FileSettings settings = FileSettings.get();
        FileSettings.ClickActivation original = settings.clickActivation.get();
        try {
            settings.clickActivation.set(FileSettings.ClickActivation.DOUBLE);
            var panel = open(parent);
            JTable table = field(panel, "table");
            FileTabs tabs = field(panel, "tabs");

            clickTableEntry(table, "child", 1);
            assertEquals(parent, edt(() -> tabs.active().current().path()));
            clickTableEntry(table, "child", 2);
            awaitEntries(panel, 1);
            assertEquals(child, edt(() -> tabs.active().current().path()));

            edt(() -> {
                tabs.navigate(parent);
                return null;
            });
            awaitEntries(panel, 2);
            settings.clickActivation.set(FileSettings.ClickActivation.SINGLE);
            clickTableEntry(table, "child", 1);
            awaitEntries(panel, 1);
            assertEquals(child, edt(() -> tabs.active().current().path()));
        } finally {
            settings.clickActivation.set(original);
        }
    }

    @Test
    void enteringAnArchiveFocusesItsFirstEntry() throws Exception {
        Path folder = Files.createDirectories(directory.resolve("archived"));
        Path archive = folder.resolve("bundle.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (String name : List.of("one.txt", "two.txt")) {
                zip.putNextEntry(new ZipEntry(name));
                zip.write('x');
                zip.closeEntry();
            }
        }

        var panel = open(folder);
        FileTabs tabs = field(panel, "tabs");
        edt(() -> {
            tabs.navigate(archive);
            return null;
        });
        awaitEntries(panel, 2);
        JTable table = field(panel, "table");
        assertEquals(0, edt(table::getSelectedRow));
        assertEquals("one.txt", edt(() -> table.getValueAt(0, 1).toString()));
    }

    @Test
    void hoverFollowsFileItemsAndKeepsTheSelectionColor() throws Exception {
        var panel = open(folder("hover", 2));
        edt(() -> {
            JTable table = field(panel, "table");
            table.setSize(500, 350);
            table.setRowSelectionInterval(0, 0);
            movePointer(table, MouseEvent.MOUSE_MOVED, 8, 2);
            assertEquals(Theme.SELECTION, table.prepareRenderer(table.getCellRenderer(0, 1), 0, 1).getBackground());
            movePointer(table, MouseEvent.MOUSE_MOVED, 8, table.getRowHeight() + 2);
            for (int column = 0; column < table.getColumnCount(); column++) {
                assertEquals(Theme.HOVER, table.prepareRenderer(table.getCellRenderer(1, column), 1, column).getBackground());
            }
            movePointer(table, MouseEvent.MOUSE_EXITED, -1, -1);
            assertNotEquals(Theme.HOVER, table.prepareRenderer(table.getCellRenderer(1, 1), 1, 1).getBackground());

            for (String name : List.of("contentList", "tileList")) {
                FileList list = field(panel, name);
                list.setSize(500, 350);
                list.setSelectedIndex(0);
                var selected = list.getCellBounds(0, 0);
                movePointer(list, MouseEvent.MOUSE_MOVED, selected.x + 1, selected.y + 1);
                assertEquals(Theme.SELECTION, list.getCellRenderer().getListCellRendererComponent(
                        list, list.getModel().getElementAt(0), 0, true, false).getBackground());
                var bounds = list.getCellBounds(1, 1);
                movePointer(list, MouseEvent.MOUSE_MOVED, bounds.x + 1, bounds.y + 1);
                assertEquals(Theme.HOVER, list.getCellRenderer().getListCellRendererComponent(
                        list, list.getModel().getElementAt(1), 1, false, false).getBackground());
                movePointer(list, MouseEvent.MOUSE_MOVED, 8, list.getHeight() - 1);
                assertEquals(list.getBackground(), list.getCellRenderer().getListCellRendererComponent(
                        list, list.getModel().getElementAt(1), 1, false, false).getBackground());
            }
            return null;
        });
    }

    @Test
    void fileTaskProgressIsHiddenWhileAnotherActivityIsShown() throws Exception {
        Path folder = folder("progress", 1);
        var panel = open(folder);
        CardLayout cards = new CardLayout();
        JPanel host = new JPanel(cards);
        host.add(panel, "files");
        host.add(new JLabel("other"), "other");
        JFrame frame = new JFrame();
        CountDownLatch started = new CountDownLatch(1);
        Task<Void> task = Task.run("テスト", context -> {
            started.countDown();
            Thread.sleep(60_000);
        });
        try {
            edt(() -> {
                frame.setContentPane(host);
                frame.setSize(900, 600);
                frame.setVisible(true);
                return null;
            });
            edt(() -> {
                var start = FileManagerPanel.class.getDeclaredMethod("startFileTask", Task.class, String.class,
                        java.util.function.Function.class, Runnable.class, Consumer.class, java.util.function.Supplier.class);
                start.setAccessible(true);
                start.invoke(panel, task, "テスト中", null, (Runnable) () -> {}, (Consumer<Throwable>) error -> {}, null);
                return null;
            });
            assertTrue(started.await(5, TimeUnit.SECONDS), "Expected the file task to start");
            List<ARXToast> shown = field(panel, "fileToasts");
            assertEquals(1, edt(() -> shown.size()));
            ARXToast first = shown.get(0);
            assertTrue(edt(first::isShowing));
            assertFalse(task.isDone());

            edt(() -> {
                cards.show(host, "other");
                return null;
            });
            assertTrue(edt(() -> ((List<?>) field(panel, "fileToasts")).isEmpty()));
            assertTrue(edt(() -> ((List<?>) field(panel, "fileTasks")).size() == 1));
            assertFalse(edt(first::isShowing));
            assertFalse(task.isDone());

            edt(() -> {
                cards.show(host, "files");
                return null;
            });
            List<ARXToast> restored = field(panel, "fileToasts");
            assertEquals(1, edt(() -> restored.size()));
            ARXToast second = restored.get(0);
            assertNotSame(first, second);
            assertTrue(edt(second::isShowing));
        } finally {
            task.cancel();
            edt(() -> {
                frame.dispose();
                return null;
            });
        }
    }

    private static void clickTableEntry(JTable table, String name, int clicks) throws Exception {
        edt(() -> {
            int row = -1;
            for (int candidate = 0; candidate < table.getRowCount(); candidate++) {
                if (name.equals(table.getValueAt(candidate, 1).toString())) {
                    row = candidate;
                    break;
                }
            }
            assertTrue(row >= 0, "Expected table row " + name);
            Rectangle bounds = table.getCellRect(row, 1, true);
            table.dispatchEvent(new MouseEvent(table, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(), 0,
                    bounds.x + 5, bounds.y + Math.min(5, bounds.height / 2), clicks, false, MouseEvent.BUTTON1));
            return null;
        });
    }

    private static void movePointer(JComponent view, int event, int x, int y) {
        view.dispatchEvent(new MouseEvent(view, event, System.currentTimeMillis(), 0, x, y, 0, false));
    }

    @Test
    void fileNamesUseAFontThatCanDisplayJapaneseAndEmoji() throws Exception {
        String name = "スーシェン☺😀.txt";
        Font preferred = new Font("Noto Sans JP", Font.PLAIN, 12);
        assumeTrue(preferred.canDisplay('ス') && preferred.canDisplayUpTo(name) >= 0);
        assumeTrue(new Font(Font.DIALOG, Font.PLAIN, 12).canDisplayUpTo(name) < 0);
        Path folder = Files.createDirectory(directory.resolve("emoji"));
        Files.writeString(folder.resolve(name), "x");
        var panel = open(folder);

        edt(() -> {
            JTable table = field(panel, "table");
            table.setFont(preferred);
            JLabel cell = (JLabel) table.prepareRenderer(table.getCellRenderer(0, 1), 0, 1);
            assertEquals(name, cell.getText());
            assertEquals(-1, cell.getFont().canDisplayUpTo(name));

            for (String view : List.of("contentList", "tileList")) {
                FileList list = field(panel, view);
                list.setFont(preferred);
                Component renderer = list.getCellRenderer().getListCellRendererComponent(
                        list, list.getModel().getElementAt(0), 0, false, false);
                JLabel label = labelWithText(renderer, name);
                assertTrue(label != null, view);
                assertEquals(-1, label.getFont().canDisplayUpTo(name), view);
            }
            return null;
        });
    }

    private static JLabel labelWithText(Component component, String text) {
        if (component instanceof JLabel label && text.equals(label.getText())) {
            return label;
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                JLabel label = labelWithText(child, text);
                if (label != null) {
                    return label;
                }
            }
        }
        return null;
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
        awaitListing(panel, entries -> entries.size() == expected, "Expected " + expected + " listed entries");
    }

    private static void awaitListing(FileManagerPanel panel, Predicate<List<Entry>> matches, String message) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (System.nanoTime() < deadline) {
            if (edt(() -> matches.test(field(panel, "entries")))) {
                // Let the deferred scroll restoration run before observing the viewport.
                edt(() -> null);
                return;
            }
            Thread.sleep(20);
        }
        fail(message);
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
