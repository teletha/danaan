/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.action.ui;

import java.awt.Color;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.List;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;

import laevatain.preference.Theme;

/** Renders one keycap per alternative and exposes the full assignment as text. */
final class ShortcutKeyCaps extends JLabel {

    private static final int PADDING = 7;

    private static final int GAP = 6;

    private List<String> captions = List.of();

    ShortcutKeyCaps() {
        setBorder(BorderFactory.createEmptyBorder(0, 14, 0, 14));
        setOpaque(true);
    }

    void display(List<String> captions, String emptyText, Color background) {
        this.captions = captions;
        setBackground(background);
        setForeground(captions.isEmpty() ? Theme.MUTED : Theme.TEXT);
        setText(captions.isEmpty() ? emptyText : String.join(" / ", captions));
        setToolTipText(getText());
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        if (captions.isEmpty()) {
            super.paintComponent(graphics);
            return;
        }
        Graphics2D g = (Graphics2D) graphics.create();
        g.setColor(getBackground());
        g.fillRect(0, 0, getWidth(), getHeight());
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setFont(getFont());
        FontMetrics metrics = g.getFontMetrics();
        Insets insets = getInsets();
        int x = insets.left;
        int right = getWidth() - insets.right;
        int height = metrics.getHeight() + 6;
        int top = (getHeight() - height) / 2;
        int baseline = top + metrics.getAscent() + 3;
        for (int index = 0; index < captions.size(); index++) {
            String caption = captions.get(index);
            int remaining = captions.size() - index - 1;
            int reserve = remaining == 0 ? 0 : GAP + metrics.stringWidth("+" + remaining);
            int width = metrics.stringWidth(caption) + 2 * PADDING;
            if (index == 0 && width + reserve > right - x) {
                int textWidth = right - x - reserve - 2 * PADDING;
                caption = SwingUtilities.layoutCompoundLabel(this, metrics, caption, null, CENTER, LEFT,
                        CENTER, LEFT, new Rectangle(Math.max(0, textWidth), height), new Rectangle(), new Rectangle(), 0);
                width = metrics.stringWidth(caption) + 2 * PADDING;
            }
            if (width + reserve > right - x) {
                g.setColor(Theme.MUTED);
                g.drawString("+" + (remaining + 1), x, baseline);
                break;
            }
            g.setColor(Theme.BACKGROUND);
            g.fillRoundRect(x, top, width, height, 7, 7);
            g.setColor(Theme.BORDER);
            g.drawRoundRect(x, top, width - 1, height - 1, 7, 7);
            g.setColor(getForeground());
            g.drawString(caption, x + PADDING, baseline);
            x += width + GAP;
        }
        g.dispose();
    }
}
