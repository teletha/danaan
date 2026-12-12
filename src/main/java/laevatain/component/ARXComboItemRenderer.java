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

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.ListCellRenderer;
import javax.swing.UIManager;

/**
 * Cell renderer for the ARX combo popups: the highlight fills the whole row while the delegated
 * content keeps a horizontal padding, so text never touches the popup edges.
 */
final class ARXComboItemRenderer extends JPanel implements ListCellRenderer<Object> {

    private ListCellRenderer<? super Object> delegate;

    private int hover = -1;

    ARXComboItemRenderer() {
        super(new BorderLayout());
        setBorder(BorderFactory.createEmptyBorder(0, 12, 0, 12));
    }

    void delegate(ListCellRenderer<? super Object> renderer) {
        this.delegate = renderer;
    }

    void hover(int index) {
        this.hover = index;
    }

    @Override
    public Component getListCellRendererComponent(JList<? extends Object> list, Object value,
            int index, boolean selected, boolean focused) {
        Component content = delegate.getListCellRendererComponent(list, value, index, selected, false);
        if (index < 0) {
            // The combo paints its own value; keep the renderer's usual appearance there.
            return content;
        }
        if (content instanceof JComponent component) {
            // The wrapper owns the background, so the delegate must not paint one of its own.
            component.setOpaque(false);
            // Drop FlatLaf's focus/selection cell border (the black outline) so deselected rows
            // do not keep a stale border around the text.
            component.setBorder(BorderFactory.createEmptyBorder());
        }
        removeAll();
        add(content, BorderLayout.CENTER);
        boolean hovered = index == hover;
        setOpaque(selected || hovered);
        setBackground(selected ? list.getSelectionBackground()
                : color("ARX.hover", "List.selectionBackground", new Color(0xE7EAEF)));
        return this;
    }

    private static Color color(String key, String fallback, Color defaultValue) {
        Color value = UIManager.getColor(key);
        if (value == null) {
            value = UIManager.getColor(fallback);
        }
        return value == null ? defaultValue : value;
    }
}
