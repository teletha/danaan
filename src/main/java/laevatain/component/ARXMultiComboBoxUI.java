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

import com.formdev.flatlaf.ui.FlatComboBoxUI;

import javax.swing.plaf.basic.ComboPopup;

/**
 * FlatLaf combo styling with the multi-select {@link ARXMultiComboPopup} drop-down.
 */
final class ARXMultiComboBoxUI extends FlatComboBoxUI {

    @Override
    protected ComboPopup createPopup() {
        return new ARXMultiComboPopup(comboBox);
    }

    /** Exposes the popup so the combo can sync its selection. */
    public ComboPopup getComboPopup() {
        return popup;
    }

    @Override
    public void paint(java.awt.Graphics g, javax.swing.JComponent c) {
        super.paint(g, c);
        java.awt.Graphics2D g2 = (java.awt.Graphics2D) g;
        Object[] oldHints = com.formdev.flatlaf.ui.FlatUIUtils.setRenderingHints(g2);
        if (arrowButton != null && arrowButton.isVisible()) {
            java.awt.Color separatorColor = buttonSeparatorColor;
            if (separatorColor == null) {
                separatorColor = javax.swing.UIManager.getColor("ComboBox.buttonSeparatorColor");
            }
            if (separatorColor == null) {
                separatorColor = javax.swing.UIManager.getColor("Component.borderColor");
            }
            if (separatorColor != null) {
                g2.setColor(separatorColor);
                float lw = (float) (buttonSeparatorWidth > 0 ? buttonSeparatorWidth : 1);
                int arrowX = arrowButton.getX();
                g2.fill(new java.awt.geom.Rectangle2D.Float(arrowX, 0, lw, c.getHeight()));
            }
        }
        com.formdev.flatlaf.ui.FlatUIUtils.resetRenderingHints(g, oldHints);
        // pillPanel and arrowButton are painted by Swing's paintChildren.
    }
}
