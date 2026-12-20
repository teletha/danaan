/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.api;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.awt.Component;
import java.awt.Graphics;

import javax.swing.Icon;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class LabelHelperTest {

    static final class Label extends JLabel implements LabelHelper<Label> {
    }

    @Test
    void captionIconAndTextLayoutKeepTheConcreteType() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Label label = new Label();
            Icon icon = icon();
            assertSame(label, label.text("Caption")
                    .icon(icon)
                    .horizontalAlignment(SwingConstants.RIGHT)
                    .verticalAlignment(SwingConstants.TOP)
                    .horizontalTextPosition(SwingConstants.LEFT)
                    .verticalTextPosition(SwingConstants.BOTTOM)
                    .iconTextGap(9));

            assertEquals("Caption", label.getText());
            assertSame(icon, label.getIcon());
            assertEquals(SwingConstants.RIGHT, label.getHorizontalAlignment());
            assertEquals(SwingConstants.TOP, label.getVerticalAlignment());
            assertEquals(SwingConstants.LEFT, label.getHorizontalTextPosition());
            assertEquals(SwingConstants.BOTTOM, label.getVerticalTextPosition());
            assertEquals(9, label.getIconTextGap());

            assertSame(label, label.text(null).icon(null));
            assertNull(label.getText());
            assertNull(label.getIcon());
        });
    }

    @Test
    void disabledIconAndLabelForCanBeSetAndCleared() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Label label = new Label();
            JTextField target = new JTextField();
            Icon disabled = icon();

            assertSame(label, label.labelFor(target));
            assertSame(target, label.getLabelFor());

            assertSame(label, label.icon(icon()).disabledIcon(disabled));
            assertSame(disabled, label.getDisabledIcon());

            assertSame(label, label.disabledIcon(null));
            assertNotSame(disabled, label.getDisabledIcon());

            assertSame(label, label.icon(null));
            assertNull(label.getDisabledIcon());

            assertSame(label, label.labelFor(null));
            assertNull(label.getLabelFor());
        });
    }

    private static Icon icon() {
        return new Icon() {
            @Override
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
            }

            @Override
            public int getIconWidth() {
                return 8;
            }

            @Override
            public int getIconHeight() {
                return 8;
            }
        };
    }
}
