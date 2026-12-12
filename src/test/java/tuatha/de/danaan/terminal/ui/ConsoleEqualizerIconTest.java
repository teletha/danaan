/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;

import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;
import com.formdev.flatlaf.util.UIScale;

import tuatha.de.danaan.terminal.ui.ConsoleEqualizerIcon;

class ConsoleEqualizerIconTest {

    @Test
    void reportsTheTrailingSlotSize() {
        ConsoleEqualizerIcon icon = new ConsoleEqualizerIcon();
        assertEquals(UIScale.scale(14), icon.getIconWidth());
        assertEquals(UIScale.scale(14), icon.getIconHeight());
    }

    @Test
    void paintsDifferentFramesAndLeavesTheBackgroundTransparent() throws Exception {
        var previous = UIManager.getLookAndFeel();
        try {
            FlatLightLaf.setup();
            ConsoleEqualizerIcon icon = new ConsoleEqualizerIcon();
            icon.setActive(true);
            icon.setPhase(0f);
            int[] first = pixels(icon);
            icon.setPhase(0.25f);
            int[] second = pixels(icon);

            assertFalse(Arrays.equals(first, second), "the animation must change shape");
            assertEquals(0, first[0] >>> 24, "the icon must not paint a background");
            assertTrue(Arrays.stream(first).anyMatch(pixel -> (pixel >>> 24) > 0), "the bars must be painted");
        } finally {
            UIManager.setLookAndFeel(previous);
        }
    }

    @Test
    void paintsNothingWhileInactive() {
        ConsoleEqualizerIcon icon = new ConsoleEqualizerIcon();
        int[] pixels = pixels(icon);
        assertTrue(Arrays.stream(pixels).allMatch(pixel -> (pixel >>> 24) == 0),
                "an idle tab must keep the slot without painting bars");
    }

    private static int[] pixels(ConsoleEqualizerIcon icon) {
        BufferedImage image = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            icon.paintIcon(null, graphics, 0, 0);
        } finally {
            graphics.dispose();
        }
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }
}
