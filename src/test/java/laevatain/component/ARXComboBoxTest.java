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

import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.List;

import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import kiss.I;

class ARXComboBoxTest {

    @Test
    void nonEditableComboIgnoresUnknownItemsWithoutChangingSelectionOrNotifying() throws Exception {
        onEdt(() -> {
            ARXComboBox<String> combo = new ARXComboBox<String>().sources("One", "Two");
            try {
                assertFalse(combo.isEditable());
                assertEquals(0, combo.getSelectedIndex());
                assertEquals("One", combo.getSelectedItem());

                List<String> changes = new ArrayList<>();
                combo.onSelected(changes::add);

                combo.selectedItem("Missing");
                assertEquals(0, combo.getSelectedIndex());
                assertEquals("One", combo.getSelectedItem());
                assertTrue(changes.isEmpty());

                combo.selectedItem("Two");
                assertEquals(1, combo.getSelectedIndex());
                assertEquals("Two", combo.getSelectedItem());
                assertEquals(List.of("Two"), changes);

                combo.selectedItem("Still missing");
                assertEquals(1, combo.getSelectedIndex());
                assertEquals("Two", combo.getSelectedItem());
                assertEquals(List.of("Two"), changes);
            } finally {
                combo.removeAllItems();
            }
        });
    }

    @Test
    void sourcesFollowInterfaceLanguageWithoutMovingSelectionOrNotifying() throws Exception {
        onEdt(() -> {
            ARXComboBox<String> combo = new ARXComboBox<String>().sources("Cancel", "Save");
            try {
                combo.selectedIndex(1);
                assertEquals(List.of("Cancel", "Save"), items(combo));
                List<String> selections = new ArrayList<>();
                List<ActionEvent> actions = new ArrayList<>();
                combo.onSelected(selections::add);
                combo.addActionListener(actions::add);

                I.Lang.set("ja");
                assertEquals(List.of("キャンセル", "保存"), items(combo));
                assertEquals(1, combo.getSelectedIndex());
                assertEquals("保存", combo.getSelectedItem());
                assertTrue(selections.isEmpty());
                assertTrue(actions.isEmpty());

                I.Lang.set("en");
                assertEquals(List.of("Cancel", "Save"), items(combo));
                assertEquals(1, combo.getSelectedIndex());
                assertEquals("Save", combo.getSelectedItem());
                assertTrue(selections.isEmpty());
                assertTrue(actions.isEmpty());

                combo.selectedIndex(0);
                assertEquals(List.of("Cancel"), selections);
                assertEquals(1, actions.size());
            } finally {
                combo.removeAllItems();
                I.Lang.set("en");
            }
        });
    }

    @Test
    void replacedSourcesShowOnlyNewItemsAndClearedItemsStayGone() throws Exception {
        onEdt(() -> {
            ARXComboBox<String> combo = new ARXComboBox<String>();
            try {
                combo.sources("Cancel");
                combo.sources("Save");
                assertEquals(List.of("Save"), items(combo));

                I.Lang.set("ja");
                assertEquals(List.of("保存"), items(combo));

                combo.removeAllItems();
                assertEquals(0, combo.getItemCount());
                I.Lang.set("en");
                I.Lang.set("ja");
                assertEquals(0, combo.getItemCount());
                assertEquals(List.of(), items(combo));
            } finally {
                combo.removeAllItems();
                I.Lang.set("en");
            }
        });
    }

    @Test
    void updateUIKeepsTheARXComboUiAndCurrentSelection() throws Exception {
        onEdt(() -> {
            ARXComboBox<String> combo = new ARXComboBox<String>().sources("One", "Two").selectedItem("Two");
            try {
                assertTrue(combo.getUI() instanceof ARXComboBoxUI);
                assertEquals(List.of("One", "Two"), items(combo));
                assertEquals(1, combo.getSelectedIndex());

                combo.updateUI();

                assertTrue(combo.getUI() instanceof ARXComboBoxUI);
                assertEquals(List.of("One", "Two"), items(combo));
                assertEquals(1, combo.getSelectedIndex());
                assertEquals("Two", combo.getSelectedItem());
            } finally {
                combo.removeAllItems();
            }
        });
    }

    private static List<String> items(ARXComboBox<?> combo) {
        List<String> items = new ArrayList<>();
        for (int i = 0; i < combo.getItemCount(); i++) {
            items.add(String.valueOf(combo.getItemAt(i)));
        }
        return items;
    }

    private static void onEdt(Runnable test) throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String previousLanguage = I.Lang.get();
            LookAndFeel previousLookAndFeel = UIManager.getLookAndFeel();
            try {
                I.Lang.set("en");
                FlatLightLaf.setup();
                test.run();
            } finally {
                I.Lang.set(previousLanguage);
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
