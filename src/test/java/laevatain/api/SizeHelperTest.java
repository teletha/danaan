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
import static org.junit.jupiter.api.Assertions.assertSame;

import java.awt.Dimension;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class SizeHelperTest {

    static final class Panel extends JPanel implements SizeHelper<Panel> {
    }

    @Test
    void dimensionHelpersCopyInputAndNullRestoresDefaults() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel fresh = new Panel();
            Dimension defaultPreferred = fresh.getPreferredSize();
            Dimension defaultMinimum = fresh.getMinimumSize();
            Dimension defaultMaximum = fresh.getMaximumSize();

            Panel panel = new Panel();
            Dimension preferred = new Dimension(40, 30);
            Dimension minimum = new Dimension(20, 10);
            Dimension maximum = new Dimension(80, 60);
            assertSame(panel, panel.preferredSize(preferred).minimumSize(minimum).maximumSize(maximum));

            preferred.setSize(99, 99);
            minimum.setSize(99, 99);
            maximum.setSize(99, 99);
            assertEquals(new Dimension(40, 30), panel.getPreferredSize());
            assertEquals(new Dimension(20, 10), panel.getMinimumSize());
            assertEquals(new Dimension(80, 60), panel.getMaximumSize());
            assertNotSame(preferred, panel.getPreferredSize());
            assertNotSame(minimum, panel.getMinimumSize());
            assertNotSame(maximum, panel.getMaximumSize());

            panel.preferredSize((Dimension) null).minimumSize((Dimension) null).maximumSize((Dimension) null);
            assertEquals(defaultPreferred, panel.getPreferredSize());
            assertEquals(defaultMinimum, panel.getMinimumSize());
            assertEquals(defaultMaximum, panel.getMaximumSize());
        });
    }

    @Test
    void fixedWidthAndHeightPinAllThreeConstraintsAndKeepTheOtherAxis() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel panel = new Panel().preferredSize(120, 45);
            assertSame(panel, panel.fixedWidth(80));
            assertEquals(new Dimension(80, 45), panel.getPreferredSize());
            assertEquals(new Dimension(80, 45), panel.getMinimumSize());
            assertEquals(new Dimension(80, 45), panel.getMaximumSize());

            assertSame(panel, panel.fixedHeight(30));
            assertEquals(new Dimension(80, 30), panel.getPreferredSize());
            assertEquals(new Dimension(80, 30), panel.getMinimumSize());
            assertEquals(new Dimension(80, 30), panel.getMaximumSize());
        });
    }

    @Test
    void alignmentHelpersSetBothAxesAndKeepTheConcreteType() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Panel panel = new Panel();
            assertSame(panel, panel.alignmentX(0.25f).alignmentY(0.75f));
            assertEquals(0.25f, panel.getAlignmentX());
            assertEquals(0.75f, panel.getAlignmentY());
        });
    }
}
