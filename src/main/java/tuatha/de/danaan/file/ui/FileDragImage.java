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
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.swing.Icon;

import com.formdev.flatlaf.util.UIScale;

import laevatain.preference.Icons;
import laevatain.preference.Theme;
import tuatha.de.danaan.util.FileIcons;

/** The small floating card which follows the pointer while files are dragged. */
public final class FileDragImage {

    private static final int HEIGHT = 52;

    private static final int ICON_SIZE = 32;

    private static final int PADDING = 12;

    private static final int MAX_TEXT = 220;

    private FileDragImage() {
    }

    public static Image create(List<Path> paths) {
        if (paths.isEmpty()) {
            return null;
        }
        Path first = paths.getFirst();
        String name = first.getFileName() == null ? first.toString() : first.getFileName().toString();
        String label = paths.size() == 1 ? name : paths.size() + " 項目";

        // The image is handed to the native drag layer in device pixels. Render every part at the
        // same scale, otherwise the icon is scaled by FlatLaf while the text stays small and the
        // two overlap.
        float scale = UIScale.getUserScaleFactor();
        Font base = Theme.font(Font.PLAIN, 13);
        Font font = base.deriveFont(Math.max(1f, base.getSize2D() * scale));
        Icon icon = Files.isDirectory(first) ? Icons.folder(ICON_SIZE, Theme.MUTED)
                : FileIcons.icon(first, ICON_SIZE);
        int iconWidth = icon.getIconWidth();
        int iconHeight = icon.getIconHeight();
        int padding = UIScale.scale(PADDING);
        int gap = UIScale.scale(PADDING);
        int height = Math.max(UIScale.scale(HEIGHT), iconHeight + padding * 2);
        int maxText = UIScale.scale(MAX_TEXT);

        BufferedImage measure = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB);
        Graphics2D measuring = measure.createGraphics();
        measuring.setFont(font);
        FontMetrics metrics = measuring.getFontMetrics();
        int textWidth = Math.min(metrics.stringWidth(label), maxText);
        measuring.dispose();

        int width = Math.max(padding * 2 + iconWidth + gap + textWidth + UIScale.scale(4),
                UIScale.scale(96));

        // Text is drawn onto an opaque card first so Java2D can use LCD antialiasing. A transparent
        // ARGB image forces grayscale AA, which is what made the small caption look washed out.
        BufferedImage card = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D text = card.createGraphics();
        try {
            text.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            text.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                    RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
            text.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
                    RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
            text.setColor(Theme.SURFACE);
            text.fillRect(0, 0, width, height);
            icon.paintIcon(null, text, padding, (height - iconHeight) / 2);
            text.setFont(font);
            text.setColor(Theme.TEXT);
            int baseline = (height - metrics.getHeight()) / 2 + metrics.getAscent();
            text.drawString(truncate(label, metrics, textWidth), padding + iconWidth + gap, baseline);
        } finally {
            text.dispose();
        }

        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            RoundRectangle2D shape = new RoundRectangle2D.Float(0.5f, 0.5f, width - 1f, height - 1f, 12, 12);
            graphics.setClip(shape);
            graphics.drawImage(card, 0, 0, null);
            graphics.setClip(null);
            graphics.setColor(Theme.BORDER);
            graphics.setStroke(new BasicStroke(1f));
            graphics.draw(shape);
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private static String truncate(String text, FontMetrics metrics, int width) {
        if (metrics.stringWidth(text) <= width) {
            return text;
        }
        String ellipsis = "…";
        int available = width - metrics.stringWidth(ellipsis);
        int end = text.length();
        while (end > 0 && metrics.stringWidth(text.substring(0, end)) > available) {
            end--;
        }
        return text.substring(0, end) + ellipsis;
    }
}
