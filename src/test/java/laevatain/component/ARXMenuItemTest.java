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
import java.awt.Cursor;
import java.awt.Graphics;
import java.util.ArrayList;
import java.util.List;

import javax.swing.Icon;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import kiss.Variable;

class ARXMenuItemTest {

    @Test
    void constructorsAndFluentChainPreserveCaptionIconAndFlags() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Icon icon = new FixedIcon(12, 12);
            assertEquals("", new ARXMenuItem().getText());
            assertEquals("Open", new ARXMenuItem("Open").getText());
            ARXMenuItem iconOnly = new ARXMenuItem(icon);
            assertSame(icon, iconOnly.getIcon());
            assertEquals("", iconOnly.getText());
            ARXMenuItem save = new ARXMenuItem("Save", icon);
            assertEquals("Save", save.getText());
            assertSame(icon, save.getIcon());

            Variable<String> caption = Variable.of("保存");
            ARXMenuItem live = new ARXMenuItem(caption, icon);
            assertEquals("保存", live.getText());
            assertSame(icon, live.getIcon());
            caption.set("Save");
            assertEquals("Save", live.getText());

            ARXMenuItem item = new ARXMenuItem();
            assertSame(item, item.text("Run").selected(true).contentAreaFilled(false).borderPainted(false)
                    .focusPainted(false).rolloverEnabled(false).horizontalAlignment(SwingConstants.LEFT)
                    .verticalAlignment(SwingConstants.CENTER).horizontalTextPosition(SwingConstants.RIGHT)
                    .verticalTextPosition(SwingConstants.CENTER).disabled(true).name("run")
                    .tooltip("Run action").focusable(false).clientProperty("key", "value").handCursor());
            assertEquals("Run", item.getText());
            assertTrue(item.isSelected());
            assertFalse(item.isContentAreaFilled());
            assertFalse(item.isBorderPainted());
            assertFalse(item.isFocusPainted());
            assertFalse(item.isRolloverEnabled());
            assertEquals(SwingConstants.LEFT, item.getHorizontalAlignment());
            assertEquals(SwingConstants.CENTER, item.getVerticalAlignment());
            assertEquals(SwingConstants.RIGHT, item.getHorizontalTextPosition());
            assertEquals(SwingConstants.CENTER, item.getVerticalTextPosition());
            assertFalse(item.isEnabled());
            assertEquals("run", item.getName());
            assertEquals("Run action", item.getToolTipText());
            assertFalse(item.isFocusable());
            assertEquals("value", item.getClientProperty("key"));
            assertEquals(Cursor.HAND_CURSOR, item.getCursor().getType());
        });
    }

    @Test
    void liveBindingCanBeReplacedAndCleared() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> first = Variable.of("Open");
            ARXMenuItem item = new ARXMenuItem();
            assertSame(item, item.bindText(first));
            assertEquals("Open", item.getText());
            first.set("開く");
            assertEquals("開く", item.getText());

            Variable<String> second = Variable.of("Close");
            assertSame(item, item.bindText(second));
            first.set("Ignored");
            assertEquals("Close", item.getText());
            second.set("閉じる");
            assertEquals("閉じる", item.getText());

            assertSame(item, item.bindText(null));
            assertNull(item.getText());
            second.set("Ignored again");
            assertNull(item.getText());
        });
    }

    @Test
    void clickingNotifiesActionsOnlyWhileEnabled() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            List<String> calls = new ArrayList<>();
            ARXMenuItem item = new ARXMenuItem("Run");
            assertSame(item, item.onAction(() -> calls.add("runnable"))
                    .onAction(event -> calls.add(event.getSource() == item ? "event" : "wrong-source")));

            item.doClick(0);
            assertEquals(List.of("event", "runnable"), calls);

            item.setEnabled(false);
            item.doClick(0);
            assertEquals(List.of("event", "runnable"), calls);
        });
    }

    private static final class FixedIcon implements Icon {

        private final int width;

        private final int height;

        FixedIcon(int width, int height) {
            this.width = width;
            this.height = height;
        }

        @Override
        public void paintIcon(Component component, Graphics graphics, int x, int y) {
        }

        @Override
        public int getIconWidth() {
            return width;
        }

        @Override
        public int getIconHeight() {
            return height;
        }
    }
}
