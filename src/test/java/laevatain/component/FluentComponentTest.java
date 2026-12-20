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

import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingUtilities;
import javax.swing.table.DefaultTableModel;

import org.junit.jupiter.api.Test;

import kiss.Variable;
import laevatain.composite.ARXNavList;

class FluentComponentTest {

    @Test
    void replacingLiveTextIgnoresUpdatesAlreadyQueuedByTheOldSource() throws Exception {
        ARXMenuItem[] item = new ARXMenuItem[1];
        ARXTextField[] field = new ARXTextField[1];
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> original = Variable.of("First");
            item[0] = new ARXMenuItem().bindText(original).selected(true);
            field[0] = new ARXTextField(12).bindText(original).editable(false);
            assertEquals("First", item[0].getText());
            assertEquals("First", field[0].getText());

            CompletableFuture.runAsync(() -> original.set("Late")).join();
            Variable<String> replacement = Variable.of("Second");
            item[0].bindText(replacement);
            field[0].bindText(null).text("Fixed");
            ARXWrapLabel wrapped = new ARXWrapLabel().bindText(replacement);
            replacement.set("New caption");
            assertEquals("New caption", wrapped.getText());
        });
        SwingUtilities.invokeAndWait(() -> {
            assertEquals("New caption", item[0].getText());
            assertTrue(item[0].isSelected());
            assertEquals("Fixed", field[0].getText());
        });
    }

    @Test
    void searchCallbackReceivesTheLatestTrimmedQuery() throws Exception {
        CompletableFuture<String> query = new CompletableFuture<>();
        SwingUtilities.invokeAndWait(() -> new ARXSearchField("Search", null, 0)
                .onQueryChanged(query::complete).text("first").text("  second  "));

        assertEquals("second", query.get(5, TimeUnit.SECONDS));
    }

    @Test
    void navListNotifiesUserSelectionButKeepsFluentPresetSilent() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<String> changes = new ArrayList<>();
            ARXNavList nav = new ARXNavList().section("Pages").onSelect(changes::add);
            var first = nav.add("first", "First", null);
            nav.add("second", "Second", null);
            assertSame(nav, nav.selected("second"));
            assertEquals("second", nav.getSelected());
            assertTrue(changes.isEmpty());

            var enter = new KeyEvent(first, KeyEvent.KEY_PRESSED, 0, 0, KeyEvent.VK_ENTER, '\n');
            for (var listener : first.getKeyListeners()) {
                listener.keyPressed(enter);
            }
            assertEquals(List.of("first"), changes);
            assertEquals("first", nav.getSelected());
        });
    }

    @Test
    void tableSelectionHelperUsesRowsAndCanBeChainedWithPropertyListeners() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXTable table = new ARXTable(new DefaultTableModel(2, 2));
            List<Integer> rows = new ArrayList<>();
            List<String> names = new ArrayList<>();
            assertSame(table, table.onSelection(event -> rows.add(table.getSelectedRow()))
                    .onPropertyChange("name", event -> names.add((String) event.getNewValue()))
                    .name("results"));

            table.getColumnModel().getSelectionModel().setSelectionInterval(1, 1);
            assertTrue(rows.isEmpty());
            table.setRowSelectionInterval(1, 1);
            assertEquals(List.of(1), rows);
            assertEquals(List.of("results"), names);
        });
    }

    @Test
    void layoutConfigurationKeepsItsTypeAndExplicitScrollPoliciesSurviveUiUpdates() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel view = new JPanel();
            ARXScrollPane scroll = new ARXScrollPane();
            assertEquals(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER, scroll.getHorizontalScrollBarPolicy());
            scroll.view(view).horizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_ALWAYS)
                    .verticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
            scroll.updateUI();
            assertSame(view, scroll.getViewport().getView());
            assertEquals(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_ALWAYS, scroll.getHorizontalScrollBarPolicy());
            assertEquals(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER, scroll.getVerticalScrollBarPolicy());

            ARXSplitPane split = new ARXSplitPane(JSplitPane.HORIZONTAL_SPLIT, scroll, new JPanel())
                    .dividerSize(6).resizeWeight(0.25).continuousLayout(true).dividerLocation(120);
            assertEquals(6, split.getDividerSize());
            assertEquals(0.25, split.getResizeWeight());
            assertTrue(split.isContinuousLayout());
            assertEquals(120, split.getDividerLocation());
        });
    }
}
