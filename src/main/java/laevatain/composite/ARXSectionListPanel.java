/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.composite;

import static laevatain.preference.Theme.Key.*;

import java.awt.Color;
import java.awt.Component;
import java.util.List;
import java.util.function.Supplier;

import javax.swing.AbstractButton;
import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.UIManager;

import laevatain.api.ComponentHelper;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;

/**
 * The shell around a sidebar list: a shared section heading above a caller-supplied scroll pane.
 * The list itself stays specialised for each host (library folders or file manager tabs).
 */
public final class ARXSectionListPanel extends JPanel implements ComponentHelper<ARXSectionListPanel> {

    private final JScrollPane scroll;

    private final MigLayout layout = new MigLayout("insets 0, gap 0, flowy, fillx, hideMode 3");

    /** A panel without a separate heading, for lists whose ARXNavList carries its own section. */
    public ARXSectionListPanel(JScrollPane scroll) {
        layout(layout).opaque(false);
        this.scroll = scroll;
        this.scroll.setBorder(BorderFactory.createEmptyBorder());
        Object background = UIManager.get(NAV_BACKGROUND);
        this.scroll.getViewport().setBackground(background instanceof Color chosen
                ? chosen : new Color(0xF1F3F6));
        add(this.scroll, "grow, push");
        InspectorSupport.register(this);
    }

    /**
     * Pads the list with MigLayout insets. A Swing border would shift the children's coordinates and
     * make MigLayout clamp text controls against the reduced bounds.
     */
    @Override
    public ARXSectionListPanel padding(int padding) {
        return padding(padding, padding, padding, padding);
    }

    @Override
    public ARXSectionListPanel padding(int top, int right, int bottom, int left) {
        layout.setLayoutConstraints(
                "insets " + top + " " + left + " " + bottom + " " + right + ", gap 0, flowy, fillx, hideMode 3");
        revalidate();
        return this;
    }

    public ARXSectionListPanel(String title, JScrollPane scroll, List<? extends Supplier<? extends AbstractButton>> actions) {
        this(title, null, scroll, actions);
    }

    public ARXSectionListPanel(String title, Component detail, JScrollPane scroll,
            List<? extends Supplier<? extends AbstractButton>> actions) {
        this(scroll);
        // A docked heading ignores the panel's insets in MigLayout, so keep the heading in the flow
        // and insert it above the scroll list; the padding then applies to the heading as well.
        add(new ARXSectionHeader(title, detail, actions), "growx", 0);
    }

    public JScrollPane scroll() {
        return scroll;
    }
}
