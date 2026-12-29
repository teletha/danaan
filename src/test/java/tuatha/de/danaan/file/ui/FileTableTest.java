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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.table.DefaultTableModel;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import tuatha.de.danaan.file.ui.FileManagerPanel.FileTable;

class FileTableTest {

    @Test
    void onlyNameExpandsAndFixedColumnsFitTheirText() throws Exception {
        onFlatLaf(() -> {
            FileTable table = table("1024.0 MB");
            assertNull(table.getTableHeader());
            table.fitColumns(0);
            table.setSize(480, 160);
            table.doLayout();
            int icons = width(table, 0);
            int name = width(table, 1);
            int size = width(table, 2);
            int date = width(table, 3);
            assertEquals(480, icons + name + size + date);
            assertFits(table, 2);
            assertFits(table, 3);

            table.setSize(780, 160);
            table.doLayout();
            assertEquals(icons, width(table, 0));
            assertEquals(name + 300, width(table, 1));
            assertEquals(size, width(table, 2));
            assertEquals(date, width(table, 3));
        });
    }

    @Test
    void refitsAfterFontChangeAndScrollsWhenThereIsNotEnoughRoom() throws Exception {
        onFlatLaf(() -> {
            FileTable table = table("8589934592.0 GB");
            table.fitColumns(0);
            int size = width(table, 2);
            int date = width(table, 3);
            table.fitColumns(Long.MAX_VALUE);
            assertTrue(width(table, 2) > size);
            assertEquals(date, width(table, 3));
            assertFits(table, 2);
            table.fitColumns(0);
            assertEquals(size, width(table, 2));

            table.setFont(table.getFont().deriveFont(30f));
            table.fitColumns(Long.MAX_VALUE);
            assertTrue(width(table, 3) > date);
            assertFits(table, 2);
            assertFits(table, 3);

            JScrollPane scroll = new JScrollPane(table);
            scroll.setSize(220, 200);
            scroll.doLayout();
            scroll.getViewport().doLayout();
            assertFalse(table.getScrollableTracksViewportWidth());
            assertTrue(scroll.getHorizontalScrollBar().isVisible());
        });
    }

    private static void onFlatLaf(Runnable test) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var previous = UIManager.getLookAndFeel();
            try {
                UIManager.setLookAndFeel(new FlatLightLaf());
                test.run();
            } catch (javax.swing.UnsupportedLookAndFeelException e) {
                throw new AssertionError(e);
            } finally {
                try {
                    UIManager.setLookAndFeel(previous);
                } catch (javax.swing.UnsupportedLookAndFeelException e) {
                    throw new AssertionError(e);
                }
            }
        });
    }

    private static FileTable table(String size) {
        return new FileTable(new DefaultTableModel(new Object[][] {{null, "長いファイル名.txt", size, "2026/12/04 23:59"}},
                new Object[] {"", "ファイル名", "サイズ", "最終更新日"}));
    }

    private static int width(FileTable table, int column) {
        return table.getColumnModel().getColumn(column).getWidth();
    }

    private static void assertFits(FileTable table, int column) {
        int preferred = table.prepareRenderer(table.getCellRenderer(0, column), 0, column).getPreferredSize().width;
        assertTrue(width(table, column) > preferred);
    }
}
