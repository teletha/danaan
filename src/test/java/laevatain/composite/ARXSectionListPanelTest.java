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
import static laevatain.preference.Theme.Key.*;

import java.awt.Color;
import java.awt.Font;
import java.awt.Insets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import net.miginfocom.swing.MigLayout;

class ARXSectionListPanelTest {

    @Test
    void scrollOnlyConstructorAdoptsTheScrollPaneAndItsBackground() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Map<String, Object> previous = new LinkedHashMap<>();
            try {
                Color navigation = new Color(0x203040);
                previous.put(NAV_BACKGROUND, UIManager.put(NAV_BACKGROUND, navigation));
                JScrollPane scroll = new JScrollPane(new JPanel());
                ARXSectionListPanel panel = new ARXSectionListPanel(scroll);
                assertSame(scroll, panel.scroll());
                assertFalse(panel.isOpaque());
                assertInstanceOf(MigLayout.class, panel.getLayout());
                assertEquals(1, panel.getComponentCount());
                assertSame(scroll, panel.getComponent(0));
                assertNotNull(scroll.getBorder());
                assertEquals(new Insets(0, 0, 0, 0), scroll.getBorder().getBorderInsets(scroll));
                assertEquals(navigation, scroll.getViewport().getBackground());

                UIManager.put(NAV_BACKGROUND, "not-a-colour");
                JScrollPane fallbackScroll = new JScrollPane(new JPanel());
                new ARXSectionListPanel(fallbackScroll);
                assertEquals(new Color(0xF1F3F6), fallbackScroll.getViewport().getBackground());
            } finally {
                previous.forEach(UIManager::put);
            }
        });
    }

    @Test
    void titledConstructorPrependsTheHeaderAndKeepsTheScrollAccessible() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Map<String, Object> previous = new LinkedHashMap<>();
            try {
                installHeaderDefaults(previous);
                previous.put(NAV_BACKGROUND, UIManager.put(NAV_BACKGROUND, new Color(0x101820)));
                JLabel detail = new JLabel("3");
                JButton action = new JButton("Add");
                AtomicInteger builds = new AtomicInteger();
                JScrollPane scroll = new JScrollPane(new JPanel());
                ARXSectionListPanel panel = new ARXSectionListPanel("Folders", detail, scroll, List.of(() -> {
                    builds.incrementAndGet();
                    return action;
                }));

                assertEquals(1, builds.get());
                assertSame(scroll, panel.scroll());
                assertEquals(2, panel.getComponentCount());
                ARXSectionHeader header = assertInstanceOf(ARXSectionHeader.class, panel.getComponent(0));
                assertSame(scroll, panel.getComponent(1));
                assertTrue(panel.getComponentZOrder(header) < panel.getComponentZOrder(scroll));

                ARXFlexPanel heading = assertInstanceOf(ARXFlexPanel.class, header.getComponent(0));
                ARXLabel title = assertInstanceOf(ARXLabel.class, heading.getComponent(0));
                assertEquals("Folders", title.getText());
                assertSame(detail, heading.getComponent(1));
                ARXFlexPanel buttons = assertInstanceOf(ARXFlexPanel.class, header.getComponent(1));
                assertEquals(1, buttons.getComponentCount());
                assertSame(action, buttons.getComponent(0));

                JScrollPane otherScroll = new JScrollPane(new JPanel());
                ARXSectionListPanel compact = new ARXSectionListPanel("Compact", otherScroll, List.of());
                assertEquals(2, compact.getComponentCount());
                ARXSectionHeader compactHeader = assertInstanceOf(ARXSectionHeader.class, compact.getComponent(0));
                assertSame(otherScroll, compact.getComponent(1));
                assertEquals(1, ((ARXFlexPanel) compactHeader.getComponent(0)).getComponentCount());
            } finally {
                previous.forEach(UIManager::put);
            }
        });
    }

    @Test
    void paddingAdjustsMigInsetsForHeadingAndScrollWithoutASwingBorder() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Map<String, Object> previous = new LinkedHashMap<>();
            try {
                installHeaderDefaults(previous);
                previous.put(NAV_BACKGROUND, UIManager.put(NAV_BACKGROUND, new Color(0x101820)));
                JScrollPane scroll = new JScrollPane(new JPanel());
                ARXSectionListPanel panel = new ARXSectionListPanel("Folders", scroll, List.of());
                panel.setSize(200, 200);
                assertSame(panel, panel.padding(1, 2, 3, 4));
                assertNull(panel.getBorder());
                panel.doLayout();
                ARXSectionHeader header = (ARXSectionHeader) panel.getComponent(0);
                assertEquals(4, header.getX());
                assertEquals(1, header.getY());
                assertEquals(194, header.getWidth());
                assertEquals(4, scroll.getX());
                assertEquals(194, scroll.getWidth());
                assertEquals(header.getY() + header.getHeight(), scroll.getY());
                assertEquals(197, scroll.getY() + scroll.getHeight());

                assertSame(panel, panel.padding(10));
                assertNull(panel.getBorder());
                panel.doLayout();
                assertEquals(10, header.getX());
                assertEquals(10, header.getY());
                assertEquals(180, header.getWidth());
                assertEquals(10, scroll.getX());
                assertEquals(180, scroll.getWidth());
                assertEquals(190, scroll.getY() + scroll.getHeight());
            } finally {
                previous.forEach(UIManager::put);
            }
        });
    }

    private static void installHeaderDefaults(Map<String, Object> previous) {
        previous.put(FONT_SECTION, UIManager.put(FONT_SECTION, new Font(Font.DIALOG, Font.BOLD, 11)));
        previous.put(FONT_LABEL, UIManager.put(FONT_LABEL, new Font(Font.DIALOG, Font.PLAIN, 13)));
        previous.put(TEXT_MUTED, UIManager.put(TEXT_MUTED, new Color(0x445566)));
    }
}
