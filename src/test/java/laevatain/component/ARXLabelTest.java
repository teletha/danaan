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

import java.awt.Color;
import java.awt.image.BufferedImage;

import javax.swing.Icon;
import javax.swing.ImageIcon;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import kiss.Variable;

class ARXLabelTest {

    @Test
    void liveCaptionFollowsUpdatesRebindsAndClears() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> caption = Variable.of("Ready");
            ARXLabel label = new ARXLabel(caption);
            assertEquals("Ready", label.getText());

            caption.set("Running");
            assertEquals("Running", label.getText());

            Variable<String> replacement = Variable.of("Done");
            assertSame(label, label.bindText(replacement));
            assertEquals("Done", label.getText());
            caption.set("Ignored");
            assertEquals("Done", label.getText());

            replacement.set("Finished");
            assertEquals("Finished", label.getText());

            assertSame(label, label.bindText(null));
            assertNull(label.getText());
            replacement.set("Ignored again");
            assertNull(label.getText());
        });
    }

    @Test
    void liveTooltipFollowsItsOwnVariableAndClearsIndependently() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> tip = Variable.of("Hint");
            ARXLabel label = new ARXLabel("Caption");
            assertSame(label, label.bindTooltip(tip));
            assertEquals("Caption", label.getText());
            assertEquals("Hint", label.getToolTipText());

            tip.set("New hint");
            assertEquals("New hint", label.getToolTipText());
            assertEquals("Caption", label.getText());

            Variable<String> replacement = Variable.of("Other hint");
            label.setToolTipText(replacement);
            tip.set("Ignored");
            assertEquals("Other hint", label.getToolTipText());

            assertSame(label, label.bindTooltip(null));
            assertNull(label.getToolTipText());
            replacement.set("Ignored too");
            assertNull(label.getToolTipText());
            assertEquals("Caption", label.getText());
        });
    }

    @Test
    void ofCreatesALeftAlignedLiveLabelAndFluentLabelHelpersKeepTheType() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> caption = Variable.of("Title");
            ARXLabel label = ARXLabel.of(caption);
            assertEquals(SwingConstants.LEFT, label.getHorizontalAlignment());
            assertEquals("Title", label.getText());
            caption.set("Renamed");
            assertEquals("Renamed", label.getText());

            Icon icon = new ImageIcon(new BufferedImage(4, 4, BufferedImage.TYPE_INT_ARGB));
            Icon disabled = new ImageIcon(new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB));
            JTextField target = new JTextField();
            assertSame(label, label.icon(icon)
                    .disabledIcon(disabled)
                    .horizontalAlignment(SwingConstants.RIGHT)
                    .verticalAlignment(SwingConstants.BOTTOM)
                    .horizontalTextPosition(SwingConstants.LEFT)
                    .verticalTextPosition(SwingConstants.TOP)
                    .iconTextGap(5)
                    .labelFor(target)
                    .color("#123456")
                    .background("#abcdef")
                    .fontSize(18));

            assertSame(icon, label.getIcon());
            assertSame(disabled, label.getDisabledIcon());
            assertEquals(SwingConstants.RIGHT, label.getHorizontalAlignment());
            assertEquals(SwingConstants.BOTTOM, label.getVerticalAlignment());
            assertEquals(SwingConstants.LEFT, label.getHorizontalTextPosition());
            assertEquals(SwingConstants.TOP, label.getVerticalTextPosition());
            assertEquals(5, label.getIconTextGap());
            assertSame(target, label.getLabelFor());
            assertEquals(new Color(0x123456), label.getForeground());
            assertEquals(new Color(0xABCDEF), label.getBackground());
            assertEquals(18, label.getFont().getSize());
            caption.set("Still live");
            assertEquals("Still live", label.getText());
        });
    }
}
