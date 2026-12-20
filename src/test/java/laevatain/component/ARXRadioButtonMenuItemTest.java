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
import java.awt.Graphics;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.ButtonGroup;
import javax.swing.Icon;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import kiss.Variable;

class ARXRadioButtonMenuItemTest {

    @Test
    void constructorsLiveCaptionAndFluentChainKeepType() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Icon icon = new FixedIcon(12, 12);
            assertEquals("", new ARXRadioButtonMenuItem().getText());

            ARXRadioButtonMenuItem plain = new ARXRadioButtonMenuItem("Option", true);
            assertEquals("Option", plain.getText());
            assertTrue(plain.isSelected());

            ARXRadioButtonMenuItem withIcon = new ARXRadioButtonMenuItem("Icon", icon, false);
            assertEquals("Icon", withIcon.getText());
            assertSame(icon, withIcon.getIcon());
            assertFalse(withIcon.isSelected());

            ARXRadioButtonMenuItem iconOnly = new ARXRadioButtonMenuItem(icon);
            assertSame(icon, iconOnly.getIcon());
            assertEquals("", iconOnly.getText());

            Variable<String> caption = Variable.of("Choice");
            ARXRadioButtonMenuItem live = new ARXRadioButtonMenuItem(caption, true);
            assertEquals("Choice", live.getText());
            assertTrue(live.isSelected());
            caption.set("選択");
            assertEquals("選択", live.getText());

            Variable<String> iconCaption = Variable.of("Second");
            ARXRadioButtonMenuItem liveIcon = new ARXRadioButtonMenuItem(iconCaption, icon, false);
            assertEquals("Second", liveIcon.getText());
            assertSame(icon, liveIcon.getIcon());
            iconCaption.set("二番目");
            assertEquals("二番目", liveIcon.getText());

            ARXRadioButtonMenuItem chain = new ARXRadioButtonMenuItem();
            assertSame(chain, chain.text("Label").selected(true).contentAreaFilled(false).borderPainted(false)
                    .focusPainted(false).rolloverEnabled(false).horizontalAlignment(SwingConstants.CENTER)
                    .disabled(true).name("radio").tooltip("Tip").focusable(false));
            assertEquals("Label", chain.getText());
            assertTrue(chain.isSelected());
            assertFalse(chain.isContentAreaFilled());
            assertFalse(chain.isBorderPainted());
            assertFalse(chain.isFocusPainted());
            assertFalse(chain.isRolloverEnabled());
            assertEquals(SwingConstants.CENTER, chain.getHorizontalAlignment());
            assertFalse(chain.isEnabled());
            assertEquals("radio", chain.getName());
            assertEquals("Tip", chain.getToolTipText());
            assertFalse(chain.isFocusable());

            Variable<String> first = Variable.of("First");
            Variable<String> replacement = Variable.of("Replacement");
            ARXRadioButtonMenuItem rebound = new ARXRadioButtonMenuItem(first);
            assertSame(rebound, rebound.bindText(replacement));
            first.set("Ignored");
            assertEquals("Replacement", rebound.getText());
            rebound.bindText(null);
            assertNull(rebound.getText());
            replacement.set("Ignored again");
            assertNull(rebound.getText());
        });
    }

    @Test
    void groupKeepsOneSelectionAndNotifiesActionsOnlyForTheClickedItem() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ButtonGroup group = new ButtonGroup();
            ARXRadioButtonMenuItem first = new ARXRadioButtonMenuItem("First", true);
            ARXRadioButtonMenuItem second = new ARXRadioButtonMenuItem("Second", false);
            group.add(first);
            group.add(second);
            assertTrue(first.isSelected());
            assertFalse(second.isSelected());

            List<String> actions = new ArrayList<>();
            AtomicInteger firstChanges = new AtomicInteger();
            first.onAction(() -> actions.add("first"));
            second.onAction(() -> actions.add("second"));
            first.onChange(event -> firstChanges.incrementAndGet());

            second.doClick(0);
            assertFalse(first.isSelected());
            assertTrue(second.isSelected());
            assertEquals(List.of("second"), actions);
            assertTrue(firstChanges.get() > 0);

            // A fluent preset updates the group silently.
            assertSame(first, first.selected(true));
            assertTrue(first.isSelected());
            assertFalse(second.isSelected());
            assertEquals(List.of("second"), actions);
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
