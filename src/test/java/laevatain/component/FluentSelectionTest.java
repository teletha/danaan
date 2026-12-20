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
import java.util.Arrays;
import java.util.List;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import kiss.I;
import laevatain.preference.Theme;

class FluentSelectionTest {

    @Test
    void comboBoxReportsTheNewItemOnceIncludingWhenCleared() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            String language = I.Lang.get();
            try {
                I.Lang.set("en");
                Theme.install();
                ARXComboBox<String> combo = new ARXComboBox<String>().sources("One", "Two").selectedItem("Two");
                List<String> changes = new ArrayList<>();
                assertSame(combo, combo.onSelected(changes::add).selectedIndex(0).selectedItem("One"));
                combo.setSelectedIndex(-1);

                assertEquals(Arrays.asList("One", null), changes);
                assertNull(combo.getSelectedItem());
            } finally {
                I.Lang.set(language);
            }
        });
    }

    @Test
    void multiComboBoxRegistersFluentListenersWithoutReplacingTheLegacyCallback() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Theme.install();
            ARXMultiComboBox<String> combo = new ARXMultiComboBox<>(List.of("One", "Two"));
            List<List<String>> legacy = new ArrayList<>();
            List<List<String>> first = new ArrayList<>();
            List<List<String>> second = new ArrayList<>();
            combo.onSelectionChange(legacy::add);

            assertSame(combo, combo.onSelected(first::add).onSelected(second::add).selectedItems(List.of("Two")));
            assertEquals(List.of("Two"), combo.getSelectedItems());
            combo.setSelectedItems(List.of());

            List<List<String>> expected = List.of(List.of("Two"), List.of());
            assertEquals(expected, legacy);
            assertEquals(expected, first);
            assertEquals(expected, second);
            assertThrows(UnsupportedOperationException.class, () -> first.getFirst().add("One"));
        });
    }

    @Test
    void listTabsAndButtonsKeepTheirConcreteTypeInSelectionChains() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXList<String> list = new ARXList<>(new String[] {"One", "Two", "Three"});
            assertSame(list, list.selectedIndex(1).selectedValue("One", false).selectedIndices(0, 2));
            assertEquals(List.of("One", "Three"), list.getSelectedValuesList());

            JPanel second = new JPanel();
            ARXTabPanel tabs = new ARXTabPanel().addTab("First", new JPanel()).addTab("Second", second)
                    .selectedIndex(1).disabled(true);
            assertSame(second, tabs.getSelectedComponent());
            assertFalse(tabs.isEnabled());

            ARXCheckBox checkBox = new ARXCheckBox("Check").selected(true).disabled(true);
            assertTrue(checkBox.isSelected());
            assertFalse(checkBox.isEnabled());
        });
    }
}
