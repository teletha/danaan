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

import java.awt.Component;
import java.awt.Container;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.Action;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.KeyStroke;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

class ARXMultiComboBoxTest {

    @Test
    void popupListSelectionDrivesItemsPillsAndBothNotificationStyles() throws Exception {
        onEdt(() -> {
            ARXMultiComboBox<String> combo = new ARXMultiComboBox<>(List.of("One", "Two", "Three"));
            List<List<String>> propertyChanges = new ArrayList<>();
            List<List<String>> legacyChanges = new ArrayList<>();
            combo.onSelected(propertyChanges::add);
            combo.onSelectionChange(legacyChanges::add);

            JList<?> list = popup(combo).getList();
            assertEquals(3, list.getModel().getSize());
            assertTrue(pillLabels(combo).isEmpty());

            list.addSelectionInterval(2, 2);
            list.addSelectionInterval(0, 0);
            assertEquals(List.of("One", "Three"), combo.getSelectedItems());
            assertEquals(List.of("One", "Three"), propertyChanges.getLast());
            assertEquals(List.of("One", "Three"), legacyChanges.getLast());
            assertEquals(List.of("One", "Three"), pillLabels(combo));

            list.removeSelectionInterval(2, 2);
            assertEquals(List.of("One"), combo.getSelectedItems());
            assertEquals(List.of("One"), propertyChanges.getLast());
            assertEquals(List.of("One"), legacyChanges.getLast());
            assertEquals(List.of("One"), pillLabels(combo));

            list.clearSelection();
            assertEquals(List.of(), combo.getSelectedItems());
            assertEquals(List.of(), propertyChanges.getLast());
            assertEquals(List.of(), legacyChanges.getLast());
            assertTrue(pillLabels(combo).isEmpty());
        });
    }

    @Test
    void setSelectedItemsUsesModelOrderIgnoresUnknownValuesAndReplacesSelection() throws Exception {
        onEdt(() -> {
            ARXMultiComboBox<String> combo = new ARXMultiComboBox<>(List.of("One", "Two", "Three"));
            assertSame(combo, combo.selectedItems(List.of("Three", "One", "Missing")));
            assertEquals(List.of("One", "Three"), combo.getSelectedItems());
            assertEquals(List.of("One", "Three"), pillLabels(combo));

            combo.setSelectedItems(List.of("Two", "Missing"));
            assertEquals(List.of("Two"), combo.getSelectedItems());
            assertEquals(List.of("Two"), pillLabels(combo));

            combo.selectedItems(List.of());
            assertEquals(List.of(), combo.getSelectedItems());
            assertTrue(pillLabels(combo).isEmpty());
        });
    }

    @Test
    void removingAPillUpdatesSelectionDisplayAndBothNotificationStylesOnce() throws Exception {
        onEdt(() -> {
            ARXMultiComboBox<String> combo = new ARXMultiComboBox<>(List.of("One", "Two", "Three"));
            List<List<String>> propertyChanges = new ArrayList<>();
            List<List<String>> legacyChanges = new ArrayList<>();
            combo.onSelected(propertyChanges::add);
            combo.onSelectionChange(legacyChanges::add);
            combo.selectedItems(List.of("One", "Three"));
            propertyChanges.clear();
            legacyChanges.clear();
            assertEquals(List.of("One", "Three"), pillLabels(combo));

            JList<?> list = popup(combo).getList();
            JButton removeFirst = removeButton(pillPanel(combo));
            assertNotNull(removeFirst);
            removeFirst.doClick(0);
            assertEquals(List.of("Three"), combo.getSelectedItems());
            assertEquals(List.of("Three"), pillLabels(combo));
            assertFalse(list.isSelectedIndex(0));
            assertTrue(list.isSelectedIndex(2));
            assertEquals(List.of(List.of("Three")), propertyChanges);
            assertEquals(List.of(List.of("Three")), legacyChanges);

            propertyChanges.clear();
            legacyChanges.clear();
            JButton removeLast = removeButton(pillPanel(combo));
            assertNotNull(removeLast);
            removeLast.doClick(0);
            assertEquals(List.of(), combo.getSelectedItems());
            assertTrue(pillLabels(combo).isEmpty());
            assertEquals(0, list.getSelectedIndices().length);
            assertEquals(List.of(List.of()), propertyChanges);
            assertEquals(List.of(List.of()), legacyChanges);
        });
    }

    @Test
    void arrowKeysStartAtTheFirstOrLastRowWhenNothingIsSelected() throws Exception {
        onEdt(() -> {
            ARXMultiComboBox<String> combo = new ARXMultiComboBox<>(List.of("One", "Two", "Three"));
            List<List<String>> changes = new ArrayList<>();
            combo.onSelected(changes::add);
            JList<?> list = popup(combo).getList();

            invokeKey(list, KeyEvent.VK_DOWN);
            assertEquals(List.of("One"), combo.getSelectedItems());
            assertEquals(List.of(List.of("One")), changes);

            list.clearSelection();
            changes.clear();
            assertTrue(combo.getSelectedItems().isEmpty());

            invokeKey(list, KeyEvent.VK_UP);
            assertEquals(List.of("Three"), combo.getSelectedItems());
            assertEquals(List.of(List.of("Three")), changes);
        });
    }

    @Test
    void updateUIKeepsTheARXMultiComboUiAndRoutesNewPopupSelections() throws Exception {
        onEdt(() -> {
            ARXMultiComboBox<String> combo = new ARXMultiComboBox<>(List.of("One", "Two", "Three"));
            List<List<String>> propertyChanges = new ArrayList<>();
            List<List<String>> legacyChanges = new ArrayList<>();
            combo.onSelected(propertyChanges::add);
            combo.onSelectionChange(legacyChanges::add);
            combo.selectedItems(List.of("Three"));

            ARXMultiComboPopup oldPopup = popup(combo);
            assertTrue(combo.getUI() instanceof ARXMultiComboBoxUI);
            assertEquals(List.of("Three"), combo.getSelectedItems());
            assertEquals(List.of("Three"), pillLabels(combo));

            combo.updateUI();

            assertTrue(combo.getUI() instanceof ARXMultiComboBoxUI);
            assertEquals(List.of("Three"), combo.getSelectedItems());
            assertEquals(List.of("Three"), pillLabels(combo));
            ARXMultiComboPopup newPopup = popup(combo);
            assertNotSame(oldPopup, newPopup);
            assertEquals(3, newPopup.getList().getModel().getSize());

            propertyChanges.clear();
            legacyChanges.clear();
            newPopup.getList().clearSelection();
            newPopup.getList().addSelectionInterval(1, 1);
            assertEquals(List.of("Two"), combo.getSelectedItems());
            assertEquals(List.of("Two"), propertyChanges.getLast());
            assertEquals(List.of("Two"), legacyChanges.getLast());
            assertEquals(List.of("Two"), pillLabels(combo));
        });
    }

    private static void invokeKey(JList<?> list, int keyCode) {
        Object mapKey = list.getInputMap(JComponent.WHEN_FOCUSED).get(KeyStroke.getKeyStroke(keyCode, 0));
        assertNotNull(mapKey);
        Action action = list.getActionMap().get(mapKey);
        assertNotNull(action);
        action.actionPerformed(new ActionEvent(list, ActionEvent.ACTION_PERFORMED, ""));
    }

    private static ARXMultiComboPopup popup(ARXMultiComboBox<?> combo) {
        return (ARXMultiComboPopup) ((ARXMultiComboBoxUI) combo.getUI()).getComboPopup();
    }

    private static JPanel pillPanel(ARXMultiComboBox<?> combo) {
        return (JPanel) combo.getEditor().getEditorComponent();
    }

    private static List<String> pillLabels(ARXMultiComboBox<?> combo) {
        List<String> labels = new ArrayList<>();
        for (Component child : pillPanel(combo).getComponents()) {
            if (child instanceof JPanel pill && pill.getComponentCount() > 0
                    && pill.getComponent(0) instanceof JLabel label) {
                labels.add(label.getText());
            }
        }
        return labels;
    }

    private static JButton removeButton(Component component) {
        if (component instanceof JButton button) {
            return button;
        }
        if (component instanceof Container container) {
            for (Component child : container.getComponents()) {
                JButton found = removeButton(child);
                if (found != null) {
                    return found;
                }
            }
        }
        return null;
    }

    private static void onEdt(Runnable test) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            LookAndFeel previousLookAndFeel = UIManager.getLookAndFeel();
            try {
                FlatLightLaf.setup();
                test.run();
            } finally {
                restoreLookAndFeel(previousLookAndFeel);
            }
        });
    }

    private static void restoreLookAndFeel(LookAndFeel lookAndFeel) {
        try {
            if (lookAndFeel != null) {
                UIManager.setLookAndFeel(lookAndFeel);
            }
        } catch (Exception e) {
            throw new AssertionError(e);
        }
    }
}
