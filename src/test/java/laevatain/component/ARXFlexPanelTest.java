/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.component;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Rectangle;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

class ARXFlexPanelTest {

    @Test
    void rowCentersItsChildrenAndCollapsesTheGapAroundAHiddenChild() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXPanel first = box(30, 10);
            ARXPanel hidden = box(90, 30).visible(false);
            ARXPanel last = box(40, 20);
            ARXFlexPanel panel = new ARXFlexPanel().gap(5).add(first).add(hidden).add(last);
            panel.setSize(300, 100);
            panel.doLayout();

            assertEquals(new Rectangle(0, 45, 30, 10), first.getBounds());
            assertEquals(new Rectangle(35, 40, 40, 20), last.getBounds());
        });
    }

    @Test
    void growingChildrenShareTheWidthWhileAPlainChildKeepsItsPreferredSize() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXPanel first = box(40, 20);
            ARXPanel second = box(40, 20);
            ARXPanel last = box(40, 20);
            ARXFlexPanel panel = new ARXFlexPanel().gap(0).grow(first, second).add(last);
            panel.setSize(300, 100);
            panel.doLayout();

            assertEquals(130, first.getWidth());
            assertEquals(first.getWidth(), second.getWidth());
            assertEquals(40, last.getWidth());
            assertEquals(20, first.getHeight());
            assertEquals(300, last.getX() + last.getWidth());
        });
    }

    @Test
    void aVerticalLayoutFillsOnlyTheAxesRequestedByEachChild() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXPanel caption = box(30, 20);
            ARXPanel field = box(50, 20);
            ARXPanel body = box(50, 20);
            ARXFlexPanel panel = new ARXFlexPanel().vertical().gap(0).add(caption).stretch(field).fill(body);
            panel.setSize(200, 120);
            panel.doLayout();

            assertEquals(new Rectangle(0, 0, 30, 20), caption.getBounds());
            assertEquals(new Rectangle(0, 20, 200, 20), field.getBounds());
            assertEquals(new Rectangle(0, 40, 200, 80), body.getBounds());
        });
    }

    @Test
    void asymmetricPaddingComposesWithThePanelsSwingBorder() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXPanel content = box(20, 20);
            ARXFlexPanel panel = new ARXFlexPanel().border(Color.GRAY, 2).padding(3, 5, 7, 11).fill(content);
            panel.setSize(200, 100);
            panel.doLayout();

            assertEquals(new Rectangle(13, 5, 180, 86), content.getBounds());
        });
    }

    @Test
    void spacersCenterFixedWidthContentWithoutGrowingIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXPanel content = box(40, 12);
            ARXFlexPanel panel = new ARXFlexPanel().gap(0).spacer().add(content).spacer();
            panel.setSize(200, 40);
            panel.doLayout();

            assertEquals(new Rectangle(80, 14, 40, 12), content.getBounds());
        });
    }

    private static ARXPanel box(int width, int height) {
        return new ARXPanel().preferredSize(width, height).minimumSize(0, 0).maximumSize(1000, 1000);
    }
}
