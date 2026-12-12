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

import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;

import javax.swing.Icon;

import com.formdev.flatlaf.util.UIScale;

import laevatain.preference.Theme;

/** Three accent bars whose heights follow a slow wave, marking a running opencode tab. */
final class ConsoleEqualizerIcon implements Icon {

    private static final int SIZE = 14;

    private static final int BARS = 3;

    private static final float MAX_HEIGHT = 10;

    private static final float MIN_HEIGHT = 3;

    /** The animation phase in the range 0 to 1. */
    private float phase;

    /** Whether the bars are drawn at all, so an idle tab can keep the slot without movement. */
    private boolean active;

    /** Advances the bars. The caller repaints the row which displays this icon. */
    void setPhase(float phase) {
        this.phase = phase;
    }

    /** Shows or hides the bars while keeping the icon's slot width. */
    void setActive(boolean active) {
        this.active = active;
    }

    @Override
    public int getIconWidth() {
        return UIScale.scale(SIZE);
    }

    @Override
    public int getIconHeight() {
        return UIScale.scale(SIZE);
    }

    @Override
    public void paintIcon(Component component, Graphics graphics, int x, int y) {
        if (!active) {
            return;
        }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            float slotWidth = getIconWidth();
            float slotHeight = getIconHeight();
            float bar = UIScale.scale(2f);
            float gap = UIScale.scale(2f);
            float total = BARS * bar + (BARS - 1) * gap;
            float left = x + (slotWidth - total) / 2f;
            float bottom = y + slotHeight;
            float min = UIScale.scale(MIN_HEIGHT);
            float max = UIScale.scale(MAX_HEIGHT);
            Color accent = Theme.ACCENT;
            g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 210));

            for (int index = 0; index < BARS; index++) {
                // The three waves are a third of a cycle apart, so the bars rise and fall in turn.
                float wave = (float) ((Math.sin((phase + index / (float) BARS) * Math.PI * 2) + 1) / 2);
                float height = min + (max - min) * wave;
                float bx = left + index * (bar + gap);
                g.fill(new RoundRectangle2D.Float(bx, bottom - height, bar, height, bar, bar));
            }
        } finally {
            g.dispose();
        }
    }
}
