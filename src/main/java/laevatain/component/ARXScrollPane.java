/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.component;

import java.awt.Color;
import java.awt.Component;
import javax.swing.JScrollPane;
import javax.swing.border.Border;

import laevatain.api.ComponentHelper;
import laevatain.composite.ARXNavList;
import laevatain.util.InspectorSupport;

/**
 * The ARX scroll container: a borderless {@link JScrollPane} whose viewport follows the pane's own
 * background and opacity. Plain Swing scroll panes regain a hairline border and an opaque default
 * viewport on every look and feel change, which breaks the flat ARX surfaces; this component keeps
 * the chrome flat across theme changes.
 * <p>
 * Horizontal scrolling is off by default and the wheel advances by one navigation row (28 pixels), matching
 * {@link ARXNavList}. {@link #setBackground(Color)} and {@link #setOpaque(boolean)} propagate to the
 * viewport, so the fluent helpers inherited from {@link ComponentHelper} style both layers at once.
 * </p>
 */
public final class ARXScrollPane extends JScrollPane implements ComponentHelper<ARXScrollPane> {
    /** The wheel increment shared by the navigation list and the folder rail. */
    private static final int UNIT_INCREMENT = 28;

    /** The border the caller installed, which a look-and-feel update must preserve. */
    private Border customBorder;

    /** True while the look and feel is installing its own border, which is not the caller's. */
    private boolean updating;

    public ARXScrollPane() {
        this(null);
        InspectorSupport.register(this);
    }

    public ARXScrollPane(Component view) {
        super(view);
        border(null).opaque(true);
        setHorizontalScrollBarPolicy(HORIZONTAL_SCROLLBAR_NEVER);
        getVerticalScrollBar().setUnitIncrement(UNIT_INCREMENT);
        // The viewport exists by now; the overrides below keep it in step with later style changes.
        getViewport().setBackground(getBackground());
        InspectorSupport.register(this);
    }

    /** Replaces the component shown in the viewport. */
    public ARXScrollPane view(Component view) {
        setViewportView(view);
        return this;
    }

    public ARXScrollPane horizontalScrollBarPolicy(int policy) {
        setHorizontalScrollBarPolicy(policy);
        return this;
    }

    public ARXScrollPane verticalScrollBarPolicy(int policy) {
        setVerticalScrollBarPolicy(policy);
        return this;
    }

    @Override
    public void updateUI() {
        updating = true;
        try {
            super.updateUI();
        } finally {
            updating = false;
        }
        // The new UI installs its default border through setBorder(). Put the caller's border back;
        // most scroll panes want none at all, and the flat ARX chrome must survive a theme switch.
        super.setBorder(customBorder);
        setOpaque(isOpaque());
        setBackground(getBackground());
        getVerticalScrollBar().setUnitIncrement(UNIT_INCREMENT);
    }

    @Override
    public void setBorder(Border border) {
        if (!updating) {
            customBorder = border;
        }
        super.setBorder(border);
    }

    @Override
    public void setBackground(Color color) {
        super.setBackground(color);
        if (getViewport() != null) {
            getViewport().setBackground(color);
        }
    }

    @Override
    public void setOpaque(boolean opaque) {
        super.setOpaque(opaque);
        if (getViewport() != null) {
            getViewport().setOpaque(opaque);
        }
    }
}
