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
import java.awt.Insets;

import javax.swing.Icon;
import javax.swing.JCheckBoxMenuItem;

import com.formdev.flatlaf.FlatClientProperties;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ButtonHelper;
import laevatain.api.ComponentHelper;
import laevatain.api.LiveTextHelper;
import laevatain.util.InspectorSupport;

/** A checkable menu item whose caption can follow a {@link Variable}. */
public final class ARXCheckBoxMenuItem extends JCheckBoxMenuItem
        implements ComponentHelper<ARXCheckBoxMenuItem>, ButtonHelper<ARXCheckBoxMenuItem>, LiveTextHelper<ARXCheckBoxMenuItem> {

    private final ARXTextBinding textBinding = new ARXTextBinding();

    private Icon trailingCheck;

    public ARXCheckBoxMenuItem(String text, boolean selected) {
        this(text, null, selected);
    }

    public ARXCheckBoxMenuItem(String text, Icon icon, boolean selected) {
        super(text, icon, selected);
        InspectorSupport.register(this);
    }

    /** Displays a trailing check mark when selected, independently of the leading icon. */
    public ARXCheckBoxMenuItem(String text, Icon icon, Icon check, boolean selected) {
        this(text, icon, selected);
        trailingCheck = check;
        // FlatLaf normally indicates selection of an icon item with a fill behind the icon.
        putClientProperty(FlatClientProperties.STYLE, "checkBackground: #00000000");
    }

    @Override
    public Insets getInsets() {
        return reserveCheckSpace(super.getInsets());
    }

    @Override
    public Insets getInsets(Insets insets) {
        return reserveCheckSpace(super.getInsets(insets));
    }

    private Insets reserveCheckSpace(Insets insets) {
        if (trailingCheck != null) {
            insets.right += trailingCheck.getIconWidth() + getIconTextGap();
        }
        return insets;
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        if (trailingCheck != null && isSelected()) {
            int x = getWidth() - getInsets().right + getIconTextGap();
            trailingCheck.paintIcon(this, graphics, x, (getHeight() - trailingCheck.getIconHeight()) / 2);
        }
    }

    public ARXCheckBoxMenuItem(Variable<String> text, boolean selected) {
        this(text, null, selected);
    }

    public ARXCheckBoxMenuItem(Variable<String> text, Icon icon, boolean selected) {
        this(ARXTextBinding.get(text), icon, selected);
        setText(text);
    }

    /** Binds the caption to a live value; passing null clears it. */
    @Override
    public void setText(Variable<String> text) {
        textBinding.bindOrClear(text, super::setText);
    }
}
