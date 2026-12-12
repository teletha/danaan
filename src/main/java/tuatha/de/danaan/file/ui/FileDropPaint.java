/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file.ui;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

import laevatain.preference.Theme;

/** Paints the accent frame around the folder a drag would move files into. */
final class FileDropPaint {

    private FileDropPaint() {
    }

    static void highlight(Graphics2D graphics, Rectangle bounds) {
        if (bounds == null || bounds.width <= 0 || bounds.height <= 0) {
            return;
        }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color accent = Theme.ACCENT;
            g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 46));
            g.fill(new RoundRectangle2D.Float(bounds.x + 1, bounds.y + 1, bounds.width - 2, bounds.height - 2,
                    10, 10));
            g.setColor(accent);
            g.setStroke(new BasicStroke(2f));
            g.draw(new RoundRectangle2D.Float(bounds.x + 1.5f, bounds.y + 1.5f, bounds.width - 3,
                    bounds.height - 3, 10, 10));
        } finally {
            g.dispose();
        }
    }
}
