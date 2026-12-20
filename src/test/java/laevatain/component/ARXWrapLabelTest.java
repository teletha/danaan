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

import java.awt.Font;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import kiss.Variable;

class ARXWrapLabelTest {

    @Test
    void narrowingTheLabelIncreasesItsHeightAndWideningItRestoresTheHeight() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXWrapLabel label = new ARXWrapLabel().font(new Font(Font.DIALOG, Font.PLAIN, 14))
                    .text("This label needs multiple lines when its column becomes narrow.");
            label.setSize(400, 100);
            int wide = label.getPreferredSize().height;
            label.setSize(100, 100);
            int narrow = label.getPreferredSize().height;
            assertTrue(narrow > wide);
            assertEquals(0, label.getMinimumSize().width);
            assertEquals(narrow, label.getMinimumSize().height);
            assertEquals(narrow, label.getMaximumSize().height);
            label.setSize(400, 100);
            assertEquals(wide, label.getPreferredSize().height);
        });
    }

    @Test
    void liveTextInvalidatesTheMeasurementWithoutChangingTheWidth() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> caption = Variable.of("Short");
            ARXWrapLabel label = new ARXWrapLabel().bindText(caption);
            label.setSize(100, 100);
            int singleLine = label.getPreferredSize().height;

            caption.set("A longer caption with enough words to wrap into several lines.");
            assertTrue(label.getPreferredSize().height > singleLine);
            label.bindText(null);
            caption.set("This value no longer belongs to the label.");
            assertEquals("", label.source());
            assertEquals(singleLine, label.getPreferredSize().height);
        });
    }

    @Test
    void fontAndBorderChangesInvalidateTheMeasurement() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXWrapLabel label = new ARXWrapLabel().text("One line").font(new Font(Font.DIALOG, Font.PLAIN, 12));
            label.setSize(400, 100);
            int originalHeight = label.getPreferredSize().height;
            label.font(new Font(Font.DIALOG, Font.PLAIN, 24));
            int largerHeight = label.getPreferredSize().height;
            int unwrappedWidth = label.unwrappedWidth();
            assertTrue(largerHeight > originalHeight);
            label.padding(2, 7, 3, 11);
            assertEquals(largerHeight + 5, label.getPreferredSize().height);
            assertEquals(unwrappedWidth + 18, label.unwrappedWidth());
        });
    }
}
