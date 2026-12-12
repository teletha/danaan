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

import javax.swing.plaf.basic.ComboPopup;

import com.formdev.flatlaf.ui.FlatComboBoxUI;

/**
 * Keeps FlatLaf's combo styling - including the arrow button - but renders the drop-down through
 * {@link ARXPopup} instead of the native popup.
 */
final class ARXComboBoxUI extends FlatComboBoxUI {

    @Override
    protected ComboPopup createPopup() {
        return new ARXComboPopup(comboBox);
    }

    @Override
    public void paint(java.awt.Graphics g, javax.swing.JComponent c) {
        super.paint(g, c);
        // Non-editable combos do not paint the arrow separator; draw one to match the multi combo.
        if (arrowButton != null && arrowButton.isVisible()) {
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g.create();
            try {
                java.awt.Color separatorColor = buttonSeparatorColor;
                if (separatorColor == null) {
                    separatorColor = javax.swing.UIManager.getColor("ComboBox.buttonSeparatorColor");
                }
                if (separatorColor == null) {
                    separatorColor = javax.swing.UIManager.getColor("Component.borderColor");
                }
                if (separatorColor != null && buttonSeparatorWidth > 0) {
                    g2.setColor(separatorColor);
                    float lw = (float) buttonSeparatorWidth;
                    int arrowX = arrowButton.getX();
                    g2.fill(new java.awt.geom.Rectangle2D.Float(arrowX, 0, lw, c.getHeight()));
                }
            } finally {
                g2.dispose();
            }
        }
    }
}
