/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicReference;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import kiss.Variable;

class ARXTabPanelTest {

    @Test
    void slidesTheIndicatorToTheSelectedTab() throws Exception {
        AtomicReference<ARXTabPanel> reference = new AtomicReference<>();
        double[] start = new double[1];

        SwingUtilities.invokeAndWait(() -> {
            ARXTabPanel tabs = new ARXTabPanel();
            tabs.addTab(Variable.of("First"), new JPanel()).addTab(Variable.of("Second"), new JPanel());
            tabs.setSize(400, 60);
            tabs.doLayout();
            tabs.setSelectedIndex(0);
            start[0] = tabs.indicatorX();
            tabs.setSelectedIndex(1);
            reference.set(tabs);
        });

        ARXTabPanel tabs = reference.get();
        assertEquals(start[0], tabs.indicatorX());
        assertTrue(tabs.targetX() > start[0], "The second tab must be to the right of the first one.");

        Thread.sleep(120);
        tabs.tick();

        assertTrue(tabs.indicatorX() > start[0]);
        assertTrue(tabs.indicatorX() < tabs.targetX());
    }

    @Test
    void indicatorFollowsTheThemedUnderlineColor() {
        ARXTabPanel tabs = new ARXTabPanel();
        java.awt.Color themed = javax.swing.UIManager.getColor("TabbedPane.underlineColor");
        java.awt.Color expected = themed == null
                ? laevatain.preference.Theme.ACCENT : new java.awt.Color(themed.getRGB(), true);
        assertEquals(expected.getRGB(), tabs.underlineColorForTest().getRGB());
    }

    @Test
    void canGiveEveryTabTheSameWidth() throws Exception {
        javax.swing.LookAndFeel previous = javax.swing.UIManager.getLookAndFeel();
        try {
            com.formdev.flatlaf.FlatLightLaf.setup();
            ARXTabPanel tabs = new ARXTabPanel();
            tabs.addTab("短い", new JPanel()).addTab("ずっと長いタブの名前", new JPanel()).uniformWidth(true);
            tabs.setSize(500, 60);
            tabs.doLayout();

            assertEquals(tabs.getBoundsAt(0).width, tabs.getBoundsAt(1).width);
        } finally {
            javax.swing.UIManager.setLookAndFeel(previous);
        }
    }

    @Test
    void addsTranslatedTabsAndSelectsByComponent() {
        ARXTabPanel tabs = new ARXTabPanel();
        JPanel first = new JPanel();
        JPanel second = new JPanel();

        tabs.addTab(Variable.of("First"), first).addTab(Variable.of("Second"), second);

        assertEquals(2, tabs.getTabCount());
        assertEquals("First", tabs.getTitleAt(0));
        assertEquals(0, tabs.getSelectedIndex());

        tabs.setSelectedComponent(second);

        assertEquals(1, tabs.getSelectedIndex());
        assertEquals(second, tabs.getSelectedComponent());
    }
}
