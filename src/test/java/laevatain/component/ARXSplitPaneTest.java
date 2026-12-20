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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import javax.swing.JPanel;
import javax.swing.JSplitPane;
import javax.swing.LookAndFeel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.plaf.basic.BasicSplitPaneUI;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.ui.FlatSplitPaneUI;

class ARXSplitPaneTest {

    @Test
    void dividerConfigurationKeepsTypeAndWiresBothComponents() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            JPanel left = new JPanel();
            JPanel right = new JPanel();
            ARXSplitPane split = new ARXSplitPane(JSplitPane.VERTICAL_SPLIT, left, right);
            assertEquals(JSplitPane.VERTICAL_SPLIT, split.getOrientation());
            assertSame(left, split.getLeftComponent());
            assertSame(right, split.getRightComponent());

            assertSame(split, split.dividerSize(9));
            assertSame(split, split.resizeWeight(0.3));
            assertSame(split, split.continuousLayout(false));
            assertEquals(9, split.getDividerSize());
            assertEquals(0.3, split.getResizeWeight(), 0.0);
            assertFalse(split.isContinuousLayout());

            split.setSize(240, 400);
            split.doLayout();
            assertSame(split, split.dividerLocation(150));
            assertEquals(150, split.getDividerLocation());
        });
    }

    @Test
    void lineDividerInstallsTheHairlineUiOnFlatLafAndIsIdempotent() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            LookAndFeel previous = UIManager.getLookAndFeel();
            try {
                FlatLightLaf.setup();
                ARXSplitPane split = new ARXSplitPane(JSplitPane.HORIZONTAL_SPLIT);
                assertTrue(split.getUI() instanceof FlatSplitPaneUI);

                assertSame(split, split.lineDivider());
                assertTrue(split.getUI() instanceof FlatSplitPaneUI);
                assertNotEquals(FlatSplitPaneUI.class, split.getUI().getClass());
                assertNotNull(((BasicSplitPaneUI) split.getUI()).getDivider());

                Object hairlineUi = split.getUI();
                assertSame(split, split.lineDivider());
                assertSame(hairlineUi, split.getUI());

                split.updateUI();
                assertTrue(split.getUI() instanceof FlatSplitPaneUI);
                assertNotEquals(FlatSplitPaneUI.class, split.getUI().getClass());
                assertNotSame(hairlineUi, split.getUI());
                assertNotNull(((BasicSplitPaneUI) split.getUI()).getDivider());
            } finally {
                try {
                    if (previous != null) {
                        UIManager.setLookAndFeel(previous);
                    }
                } catch (Exception e) {
                    fail("Could not restore the previous look and feel", e);
                }
            }
        });
    }
}
