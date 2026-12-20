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

import java.util.ArrayList;
import java.util.List;

import javax.swing.DefaultListModel;
import javax.swing.ListSelectionModel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class ARXListTest {

    @Test
    void modelConstructorTracksModelMutationsAndArrayConstructorKeepsOrder() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            DefaultListModel<String> model = new DefaultListModel<>();
            model.addElement("Alpha");
            ARXList<String> list = new ARXList<>(model);
            assertSame(model, list.getModel());
            assertEquals(1, list.getModel().getSize());
            assertEquals("Alpha", list.getModel().getElementAt(0));

            model.addElement("Beta");
            assertEquals(2, list.getModel().getSize());
            assertEquals("Beta", list.getModel().getElementAt(1));

            model.remove(0);
            assertEquals(1, list.getModel().getSize());
            assertEquals("Beta", list.getModel().getElementAt(0));

            ARXList<String> fromArray = new ARXList<>(new String[] {"One", "Two"});
            assertEquals(2, fromArray.getModel().getSize());
            assertEquals("One", fromArray.getModel().getElementAt(0));
            assertEquals("Two", fromArray.getModel().getElementAt(1));
        });
    }

    @Test
    void selectionHelpersNotifyTheFluentListenerAndReportFinalSelections() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXList<String> list = new ARXList<>(new String[] {"One", "Two", "Three"});
            List<List<String>> changes = new ArrayList<>();
            assertSame(list, list.onSelection(event -> {
                assertFalse(event.getValueIsAdjusting());
                changes.add(list.getSelectedValuesList());
            }));

            assertSame(list, list.selectedIndex(1));
            assertEquals("Two", list.getSelectedValue());
            assertEquals(List.of(List.of("Two")), changes);

            assertSame(list, list.selectedIndices(0, 2));
            assertEquals(List.of("One", "Three"), list.getSelectedValuesList());
            assertEquals(List.of("One", "Three"), changes.getLast());

            assertSame(list, list.selectedIndices());
            assertTrue(list.getSelectedValuesList().isEmpty());
            assertTrue(changes.getLast().isEmpty());

            list.selectedIndex(1);
            list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
            list.selectedIndices(0, 2);
            assertEquals(List.of("Three"), list.getSelectedValuesList());
        });
    }

    @Test
    void selectedValueMatchesByEqualityAndNullClearsSelection() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXList<String> list = new ARXList<>(new String[] {"One", "Two", "Three"});
            assertSame(list, list.selectedValue(new String("Two"), false));
            assertEquals(1, list.getSelectedIndex());
            assertEquals("Two", list.getSelectedValue());

            list.selectedValue("Three", false);
            assertEquals(2, list.getSelectedIndex());
            assertEquals("Three", list.getSelectedValue());

            assertSame(list, list.selectedValue(null, false));
            assertEquals(-1, list.getSelectedIndex());
            assertNull(list.getSelectedValue());
        });
    }
}
