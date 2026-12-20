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
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.JMenuItem;
import javax.swing.SwingUtilities;
import javax.swing.event.PopupMenuEvent;

import org.junit.jupiter.api.Test;

import kiss.Variable;

class ARXContextMenuTest {

    @Test
    void rebuildingDisposesTheRemovedItemsLiveCaption() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> caption = Variable.of("Original");
            ARXContextMenu menu = ARXContextMenu.of(popup -> popup.menu(caption));
            prepareOpening(menu);
            var first = (JMenuItem) menu.getComponent(0);
            assertEquals("Original", first.getText());

            prepareOpening(menu);
            var replacement = (JMenuItem) menu.getComponent(0);
            assertNotSame(first, replacement);
            assertNull(first.getParent());
            assertEquals(1, menu.getComponentCount());
            caption.set("Translated");
            assertEquals("Translated", replacement.getText());
            assertEquals("Original", first.getText());
        });
    }

    @Test
    void aStaticMenuReusesItsItemsAcrossOpenings() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            AtomicInteger builds = new AtomicInteger();
            ARXContextMenu menu = ARXContextMenu.of(false, popup -> popup.menu("Item " + builds.incrementAndGet()));
            prepareOpening(menu);
            var first = (JMenuItem) menu.getComponent(0);

            prepareOpening(menu);
            assertEquals(1, builds.get());
            assertSame(first, menu.getComponent(0));
        });
    }

    @Test
    void aCheckEntryReportsTheNewValueButModelUpdatesDoNotRunTheAction() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<Boolean> checked = Variable.of(false);
            List<Boolean> actions = new ArrayList<>();
            ARXContextMenu menu = new ARXContextMenu();
            var entry = menu.check("Enabled").value(checked).action(actions::add);
            JMenuItem item = entry.item();

            checked.set(true);
            assertTrue(item.isSelected());
            assertTrue(actions.isEmpty());

            item.doClick(0);
            assertFalse(item.isSelected());
            assertEquals(List.of(false), actions);
        });
    }

    @Test
    void shortcutCaptionIsAccessibleAndDoesNotRegisterAnAccelerator() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var entry = new ARXContextMenu().menu("Open");
            JMenuItem item = entry.item();
            var originalBorder = item.getBorder();
            entry.shortcut("Ctrl+O");
            assertEquals("Ctrl+O", item.getAccessibleContext().getAccessibleDescription());
            assertNull(item.getAccelerator());
            assertNotSame(originalBorder, item.getBorder());

            entry.shortcut("");
            assertNull(item.getAccessibleContext().getAccessibleDescription());
            assertSame(originalBorder, item.getBorder());
        });
    }

    /** Exercise preparation without asking Swing to show a desktop popup. */
    private static void prepareOpening(ARXContextMenu menu) {
        PopupMenuEvent event = new PopupMenuEvent(menu);
        for (var listener : menu.getPopupMenuListeners()) {
            listener.popupMenuWillBecomeVisible(event);
        }
    }
}
