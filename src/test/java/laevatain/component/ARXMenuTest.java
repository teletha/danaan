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

import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import kiss.Variable;

class ARXMenuTest {

    @Test
    void variableConstructorFollowsChangesAndRebindingReplacesTheSource() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> first = Variable.of("File");
            ARXMenu menu = new ARXMenu(first);
            assertEquals("File", menu.getText());

            first.set("ファイル");
            assertEquals("ファイル", menu.getText());

            Variable<String> second = Variable.of("Edit");
            assertSame(menu, menu.bindText(second));
            first.set("Ignored");
            assertEquals("Edit", menu.getText());
            second.set("編集");
            assertEquals("編集", menu.getText());

            assertSame(menu, menu.bindText(null));
            assertNull(menu.getText());
            second.set("Ignored again");
            assertNull(menu.getText());
        });
    }

    @Test
    void fluentHelpersTearOffConstructorsAndNestedSubmenusBehaveAsMenus() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXMenu tearOff = new ARXMenu("View", true);
            assertEquals("View", tearOff.getText());

            Variable<String> caption = Variable.of("Help");
            ARXMenu live = new ARXMenu(caption, true);
            assertEquals("Help", live.getText());
            caption.set("ヘルプ");
            assertEquals("ヘルプ", live.getText());

            assertSame(tearOff, tearOff.text("View").contentAreaFilled(false).borderPainted(false)
                    .rolloverEnabled(false).horizontalAlignment(SwingConstants.LEFT).name("view-menu")
                    .tooltip("View menu").focusable(false).disabled(false));
            assertEquals("View", tearOff.getText());
            assertFalse(tearOff.isContentAreaFilled());
            assertFalse(tearOff.isBorderPainted());
            assertFalse(tearOff.isRolloverEnabled());
            assertEquals(SwingConstants.LEFT, tearOff.getHorizontalAlignment());
            assertEquals("view-menu", tearOff.getName());
            assertEquals("View menu", tearOff.getToolTipText());
            assertFalse(tearOff.isFocusable());
            assertTrue(tearOff.isEnabled());

            ARXMenu root = new ARXMenu("File");
            ARXMenu submenu = new ARXMenu("Recent");
            ARXMenuItem open = new ARXMenuItem("Open");
            ARXMenuItem project = new ARXMenuItem("Project");

            root.add(open);
            root.add(submenu);
            submenu.add(project);

            assertEquals(2, root.getItemCount());
            assertSame(open, root.getMenuComponent(0));
            assertSame(submenu, root.getMenuComponent(1));
            assertEquals(1, submenu.getItemCount());
            assertSame(project, submenu.getMenuComponent(0));
            assertSame(submenu.getPopupMenu(), project.getParent());
            assertSame(root.getPopupMenu(), submenu.getParent());

            root.remove(open);
            assertEquals(1, root.getItemCount());
            assertSame(submenu, root.getMenuComponent(0));
            assertNull(open.getParent());
        });
    }
}
