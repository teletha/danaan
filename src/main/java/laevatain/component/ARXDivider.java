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

import static laevatain.preference.Theme.Key.HAIRLINE;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;

import javax.swing.SwingConstants;

import laevatain.util.ThemedColor;

/** A theme-aware divider, one pixel thick along its short axis. */
public final class ARXDivider extends ARXPanel {

    private static final Color LINE = ThemedColor.of(HAIRLINE, new Color(0xE2E5EA));

    private final boolean vertical;

    /** Creates a horizontal divider. */
    public ARXDivider() {
        this(SwingConstants.HORIZONTAL);
    }

    /** Creates a divider with {@link SwingConstants#HORIZONTAL} or {@link SwingConstants#VERTICAL} orientation. */
    public ARXDivider(int orientation) {
        if (orientation != SwingConstants.HORIZONTAL && orientation != SwingConstants.VERTICAL) {
            throw new IllegalArgumentException("Invalid divider orientation: " + orientation);
        }
        vertical = orientation == SwingConstants.VERTICAL;
        setOpaque(false);
        setForeground(LINE);
        setMinimumSize(new Dimension(1, 1));
        setPreferredSize(new Dimension(1, 1));
        setMaximumSize(vertical ? new Dimension(1, Integer.MAX_VALUE) : new Dimension(Integer.MAX_VALUE, 1));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        paintLine(graphics, getForeground(), vertical, 0, 0, getWidth(), getHeight());
    }

    static void paintLine(Graphics graphics, boolean vertical, int x, int y, int width, int height) {
        paintLine(graphics, LINE, vertical, x, y, width, height);
    }

    private static void paintLine(Graphics graphics, Color color, boolean vertical, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        graphics.setColor(color);
        if (vertical) {
            graphics.fillRect(x + width / 2, y, 1, height);
        } else {
            graphics.fillRect(x, y + height / 2, width, 1);
        }
    }
}
