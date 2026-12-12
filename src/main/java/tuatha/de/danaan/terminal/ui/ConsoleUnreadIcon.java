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

import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;

import javax.swing.Icon;

import com.formdev.flatlaf.util.UIScale;

import laevatain.preference.Theme;

/** Wraps a tab icon with the unread notification dot at its top-right corner. */
final class ConsoleUnreadIcon implements Icon {

    private final Icon base;

    ConsoleUnreadIcon(Icon base) {
        this.base = base;
    }

    @Override
    public int getIconWidth() {
        return base.getIconWidth();
    }

    @Override
    public int getIconHeight() {
        return base.getIconHeight();
    }

    @Override
    public void paintIcon(Component component, Graphics graphics, int x, int y) {
        base.paintIcon(component, graphics, x, y);

        int dot = UIScale.scale(5);
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(Theme.DANGER);
            g.fillOval(x + getIconWidth() - dot, y, dot, dot);
        } finally {
            g.dispose();
        }
    }
}
