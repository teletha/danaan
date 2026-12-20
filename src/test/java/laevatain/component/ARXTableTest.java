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

import java.beans.PropertyChangeEvent;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

import org.junit.jupiter.api.Test;

class ARXTableTest {

    @Test
    void modelConstructorTracksRowsValuesAndStructuralUpdates() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            DefaultTableModel model = new DefaultTableModel(new Object[][] {{"A", 1}, {"B", 2}},
                    new String[] {"Name", "Count"});
            ARXTable table = new ARXTable(model);
            assertSame(model, table.getModel());
            assertEquals(2, table.getRowCount());
            assertEquals(2, table.getColumnCount());
            assertEquals("Name", table.getColumnName(0));
            assertEquals("A", table.getValueAt(0, 0));
            assertEquals(2, table.getValueAt(1, 1));

            model.addRow(new Object[] {"C", 3});
            assertEquals(3, table.getRowCount());
            assertEquals("C", table.getValueAt(2, 0));

            model.setValueAt("Changed", 0, 0);
            assertEquals("Changed", table.getValueAt(0, 0));

            model.removeRow(1);
            assertEquals(2, table.getRowCount());
            assertEquals("C", table.getValueAt(1, 0));
        });
    }

    @Test
    void changeSelectionSelectsRowsAndClearNotifiesTheFluentListener() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXTable table = new ARXTable(new DefaultTableModel(3, 2));
            List<List<Integer>> selections = new ArrayList<>();
            assertSame(table, table.onSelection(event -> {
                assertFalse(event.getValueIsAdjusting());
                selections.add(selectedRows(table));
            }));

            table.changeSelection(0, 1, false, false);
            assertEquals(0, table.getSelectedRow());
            assertEquals(1, table.getSelectedColumn());

            table.changeSelection(1, 0, false, true);
            assertEquals(List.of(0, 1), selectedRows(table));
            table.clearSelection();
            assertTrue(selectedRows(table).isEmpty());

            List<List<Integer>> expected = List.of(List.of(0), List.of(0, 1), List.of());
            assertEquals(expected, selections);
        });
    }

    @Test
    void setModelReplacesDataClearsSelectionAndFiresThePropertyChange() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            DefaultTableModel first = new DefaultTableModel(2, 1);
            ARXTable table = new ARXTable(first);
            table.setRowSelectionInterval(1, 1);
            List<PropertyChangeEvent> changes = new ArrayList<>();
            assertSame(table, table.onPropertyChange("model", changes::add));

            DefaultTableModel replacement = new DefaultTableModel(3, 2);
            table.setModel(replacement);

            assertSame(replacement, table.getModel());
            assertEquals(3, table.getRowCount());
            assertEquals(2, table.getColumnCount());
            assertEquals(-1, table.getSelectedRow());
            assertEquals(1, changes.size());
            PropertyChangeEvent event = changes.get(0);
            assertSame(table, event.getSource());
            assertSame(first, event.getOldValue());
            assertSame(replacement, event.getNewValue());
        });
    }

    private static List<Integer> selectedRows(ARXTable table) {
        return Arrays.stream(table.getSelectedRows()).boxed().toList();
    }
}
