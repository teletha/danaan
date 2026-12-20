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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.awt.Color;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.LayoutManager;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.border.Border;
import javax.swing.border.CompoundBorder;
import javax.swing.border.EmptyBorder;

import org.junit.jupiter.api.Test;

class LayoutHelperTest {

    static final class Panel extends JPanel implements LayoutHelper<Panel> {
    }

    @Test
    void marginAndPaddingComposeAroundTheVisibleBorderInInsetsOrder() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel panel = new Panel();
            Border line = BorderFactory.createLineBorder(Color.RED, 2);
            assertSame(panel, panel.border(line).margin(1, 2, 3, 4).padding(5, 6, 7, 8));

            Insets insets = panel.getBorder().getBorderInsets(panel);
            assertEquals(8, insets.top);
            assertEquals(10, insets.right);
            assertEquals(12, insets.bottom);
            assertEquals(14, insets.left);

            CompoundBorder outer = assertInstanceOf(CompoundBorder.class, panel.getBorder());
            assertInstanceOf(EmptyBorder.class, outer.getInsideBorder());
            CompoundBorder inner = assertInstanceOf(CompoundBorder.class, outer.getOutsideBorder());
            assertInstanceOf(EmptyBorder.class, inner.getOutsideBorder());
            assertSame(line, inner.getInsideBorder());
        });
    }

    @Test
    void visibleBorderReplacesTheCompositionAndNullClearsIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel panel = new Panel();
            panel.border(Color.BLACK, 2).margin(4).padding(3);

            Border replacement = BorderFactory.createLineBorder(Color.BLUE, 3);
            assertSame(panel, panel.border(replacement));
            assertSame(replacement, panel.getBorder());
            assertInsets(3, 3, 3, 3, panel.getBorder().getBorderInsets(panel));

            assertSame(panel, panel.border((Border) null));
            assertNull(panel.getBorder());
        });
    }

    @Test
    void layoutAndShorthandHelpersKeepTheConcreteTypeAndInsetsOrder() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel panel = new Panel();
            LayoutManager layout = new GridLayout(2, 1);
            assertSame(panel, panel.layout(layout));
            assertSame(layout, panel.getLayout());

            Panel uniform = new Panel().margin(4).padding(5);
            assertInsets(9, 9, 9, 9, uniform.getBorder().getBorderInsets(uniform));

            Panel axisMargin = new Panel().margin(2, 3);
            assertInsets(2, 3, 2, 3, axisMargin.getBorder().getBorderInsets(axisMargin));

            Panel sidesMargin = new Panel().margin(1, 2, 3);
            assertInsets(1, 2, 3, 2, sidesMargin.getBorder().getBorderInsets(sidesMargin));

            Panel axisPadding = new Panel().padding(2, 3);
            assertInsets(2, 3, 2, 3, axisPadding.getBorder().getBorderInsets(axisPadding));

            Panel sidesPadding = new Panel().padding(1, 2, 3);
            assertInsets(1, 2, 3, 2, sidesPadding.getBorder().getBorderInsets(sidesPadding));

            Panel line = new Panel().border(Color.GREEN, 4);
            assertInsets(4, 4, 4, 4, line.getBorder().getBorderInsets(line));

            Panel matte = new Panel().border(Color.RED, 1, 2, 3, 4);
            assertInsets(1, 2, 3, 4, matte.getBorder().getBorderInsets(matte));
        });
    }

    private static void assertInsets(int top, int right, int bottom, int left, Insets insets) {
        assertEquals(top, insets.top, "top");
        assertEquals(right, insets.right, "right");
        assertEquals(bottom, insets.bottom, "bottom");
        assertEquals(left, insets.left, "left");
    }
}
