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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import javax.swing.Icon;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import tuatha.de.danaan.terminal.ui.ConsoleUnreadIcon;

class ConsoleUnreadIconTest {

    @Test
    void keepsTheBaseSizeAndPaintsADotAtTheTopRight() throws Exception {
        var previous = UIManager.getLookAndFeel();
        try {
            FlatLightLaf.setup();
            Icon base = new Icon() {
                @Override
                public int getIconWidth() {
                    return 16;
                }

                @Override
                public int getIconHeight() {
                    return 16;
                }

                @Override
                public void paintIcon(Component component, Graphics graphics, int x, int y) {
                    // The wrapper must reserve the base size even when the base paints nothing.
                }
            };
            ConsoleUnreadIcon icon = new ConsoleUnreadIcon(base);

            assertEquals(16, icon.getIconWidth());
            assertEquals(16, icon.getIconHeight());

            BufferedImage image = paint(icon);
            assertTrue((image.getRGB(15, 1) >>> 24) > 0, "the unread dot must sit in the top-right corner");
            assertEquals(0, image.getRGB(0, 15) >>> 24, "the rest of the icon must stay transparent");
        } finally {
            UIManager.setLookAndFeel(previous);
        }
    }

    private static BufferedImage paint(Icon icon) {
        BufferedImage image = new BufferedImage(icon.getIconWidth(), icon.getIconHeight(),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            icon.paintIcon(null, graphics, 0, 0);
        } finally {
            graphics.dispose();
        }
        return image;
    }
}
