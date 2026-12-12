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

import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;

import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.plaf.ComponentUI;

import com.formdev.flatlaf.ui.FlatCheckBoxUI;
import com.formdev.flatlaf.util.UIScale;

/**
 * Nudges a check box caption up by one pixel.
 * <p>
 * FlatLaf centres the icon on the font's full line box, which leaves Japanese captions looking a
 * little low next to the box. Raising only the text keeps the icon and its focus ring in place and
 * puts both on the same optical line without touching the layout.
 * </p>
 */
public class ARXCheckBoxUI extends FlatCheckBoxUI {

    public ARXCheckBoxUI() {
        super(false);
    }

    /** Creates the delegate for one check box; declared here so UIManager finds this class. */
    public static ComponentUI createUI(JComponent component) {
        return new ARXCheckBoxUI();
    }

    @Override
    protected void paintText(Graphics graphics, AbstractButton button, Rectangle textRect, String text) {
        Graphics2D shifted = (Graphics2D) graphics.create();
        try {
            shifted.translate(0, -UIScale.scale(1));
            super.paintText(shifted, button, textRect, text);
        } finally {
            shifted.dispose();
        }
    }
}
