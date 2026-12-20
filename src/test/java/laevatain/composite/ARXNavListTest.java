/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.composite;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Container;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import kiss.Variable;

class ARXNavListTest {

    @Test
    void filteringAndRestoringRowsPreservesTheHeaderAndSelectedRow() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXNavList nav = new ARXNavList().section("Folders");
            JPanel searchHeader = new JPanel();
            nav.setHeader(searchHeader);
            Container headerHolder = searchHeader.getParent();
            var first = nav.add("first", "First", null);
            var second = nav.add("second", "Second", null);
            nav.selected("first");

            nav.setVisible("first", false);
            nav.setVisible("second", false);
            assertTrue(visibleRows(nav).isEmpty());
            assertSame(headerHolder, searchHeader.getParent());
            assertSame(nav, headerHolder.getParent());
            assertEquals("first", nav.getSelected());
            assertSame(first, nav.row("first"));

            nav.setVisible("second", true);
            nav.setVisible("first", true);
            assertEquals(List.of(first, second), visibleRows(nav));
            assertTrue(nav.getComponentZOrder(headerHolder) < nav.getComponentZOrder(first));
            assertEquals("first", nav.getSelected());
        });
    }

    @Test
    void partialAlignmentIgnoresUnknownKeysAndReusesHiddenAndVisibleRows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXNavList nav = new ARXNavList();
            var a = nav.add("a", "A", null);
            var b = nav.add("b", "B", null);
            var c = nav.add("c", "C", null);
            nav.setVisible("b", false);

            nav.align(List.of("c", "unknown", "b"));
            assertEquals(List.of("c", "b", "a"), nav.keys());
            assertEquals(List.of(c, a), visibleRows(nav));
            assertSame(b, nav.row("b"));
            nav.setVisible("b", true);
            assertEquals(List.of(c, b, a), visibleRows(nav));
        });
    }

    @Test
    void removingASelectedRowClearsSelectionWithoutReportingAUserAction() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<String> actions = new ArrayList<>();
            ARXNavList nav = new ARXNavList().onSelect(actions::add);
            var remaining = nav.add("remaining", "Remaining", null);
            var removed = nav.add("removed", "Removed", null);
            nav.selected("removed");

            nav.remove("removed");

            assertNull(nav.getSelected());
            assertNull(nav.row("removed"));
            assertNull(removed.getParent());
            assertEquals(List.of(remaining), visibleRows(nav));
            assertTrue(actions.isEmpty());
        });
    }

    @Test
    void aReboundTooltipIgnoresTheOldSourceAndCanBeCleared() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXNavList.Row row = new ARXNavList().add("row", "Row", null);
            Variable<String> old = Variable.of("Old");
            Variable<String> current = Variable.of("Current");
            row.setToolTipText(old);
            row.setToolTipText(current);
            old.set("Not displayed");
            assertEquals("Current", row.getToolTipText());
            current.set("New wording");
            assertEquals("New wording", row.getToolTipText());

            row.setToolTipText((Variable<String>) null);
            current.set("No longer displayed");
            assertNull(row.getToolTipText());
        });
    }

    private static List<ARXNavList.Row> visibleRows(ARXNavList list) {
        return Arrays.stream(list.getComponents()).filter(ARXNavList.Row.class::isInstance)
                .map(ARXNavList.Row.class::cast).toList();
    }
}
