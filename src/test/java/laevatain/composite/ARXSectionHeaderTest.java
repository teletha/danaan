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
import java.awt.Dimension;
import java.awt.Font;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import net.miginfocom.swing.MigLayout;

class ARXSectionHeaderTest {

    @Test
    void buildsHeadingDetailAndActionButtonsWithConfiguredFonts() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Map<String, Object> previous = new LinkedHashMap<>();
            try {
                Font sectionFont = new Font(Font.DIALOG, Font.BOLD, 11);
                Font labelFont = new Font(Font.DIALOG, Font.PLAIN, 13);
                Color muted = new Color(0x123456);
                previous.put(FONT_SECTION, UIManager.put(FONT_SECTION, sectionFont));
                previous.put(FONT_LABEL, UIManager.put(FONT_LABEL, labelFont));
                previous.put(TEXT_MUTED, UIManager.put(TEXT_MUTED, muted));

                AtomicInteger supplied = new AtomicInteger();
                JButton first = new JButton("Add");
                JButton second = new JButton("Remove");
                JLabel detail = new JLabel("12");
                ARXSectionHeader header = new ARXSectionHeader("Library", detail, List.of(() -> {
                    supplied.incrementAndGet();
                    return first;
                }, () -> {
                    supplied.incrementAndGet();
                    return second;
                }));

                assertEquals(2, supplied.get());
                assertFalse(header.isOpaque());
                assertInstanceOf(MigLayout.class, header.getLayout());
                assertEquals(2, header.getComponentCount());
                ARXFlexPanel heading = assertInstanceOf(ARXFlexPanel.class, header.getComponent(0));
                ARXFlexPanel buttons = assertInstanceOf(ARXFlexPanel.class, header.getComponent(1));
                assertEquals(2, heading.getComponentCount());
                ARXLabel title = assertInstanceOf(ARXLabel.class, heading.getComponent(0));
                assertEquals("Library", title.getText());
                assertEquals(sectionFont, title.getFont());
                assertEquals(muted, title.getForeground());
                assertSame(detail, heading.getComponent(1));
                assertEquals(2, buttons.getComponentCount());
                assertSame(first, buttons.getComponent(0));
                assertSame(second, buttons.getComponent(1));
                assertEquals(labelFont, first.getFont());
                assertEquals(labelFont, second.getFont());

                ARXSectionHeader simple = new ARXSectionHeader("Simple", List.of());
                ARXFlexPanel simpleHeading = assertInstanceOf(ARXFlexPanel.class, simple.getComponent(0));
                ARXFlexPanel simpleButtons = assertInstanceOf(ARXFlexPanel.class, simple.getComponent(1));
                assertEquals(1, simpleHeading.getComponentCount());
                assertEquals("Simple", ((ARXLabel) simpleHeading.getComponent(0)).getText());
                assertEquals(0, simpleButtons.getComponentCount());
            } finally {
                previous.forEach(UIManager::put);
            }
        });
    }

    @Test
    void headingClaimsSpareWidthWhileButtonsStayAtTheRightEdge() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Map<String, Object> previous = new LinkedHashMap<>();
            try {
                previous.put(FONT_SECTION, UIManager.put(FONT_SECTION, new Font(Font.DIALOG, Font.BOLD, 11)));
                previous.put(FONT_LABEL, UIManager.put(FONT_LABEL, new Font(Font.DIALOG, Font.PLAIN, 13)));
                previous.put(TEXT_MUTED, UIManager.put(TEXT_MUTED, new Color(0x333333)));
                JButton button = new JButton("Add");
                button.setPreferredSize(new Dimension(40, 20));
                ARXSectionHeader header = new ARXSectionHeader("Folders", List.of(() -> button));
                header.setSize(300, 60);
                header.doLayout();

                ARXFlexPanel heading = (ARXFlexPanel) header.getComponent(0);
                ARXFlexPanel buttons = (ARXFlexPanel) header.getComponent(1);
                assertEquals(0, heading.getX());
                assertEquals(300, buttons.getX() + buttons.getWidth());
                assertTrue(heading.getWidth() > heading.getPreferredSize().width);
                assertTrue(heading.getX() + heading.getWidth() <= buttons.getX());
                assertTrue(heading.getY() >= 0 && heading.getY() + heading.getHeight() <= 60);
                assertTrue(buttons.getY() >= 0 && buttons.getY() + buttons.getHeight() <= 60);
            } finally {
                previous.forEach(UIManager::put);
            }
        });
    }
}
