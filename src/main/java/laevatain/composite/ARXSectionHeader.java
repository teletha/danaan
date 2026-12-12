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

import java.awt.Component;
import java.awt.Font;
import java.util.List;
import java.util.function.Supplier;

import javax.swing.AbstractButton;
import javax.swing.JPanel;
import javax.swing.UIManager;

import laevatain.api.ComponentHelper;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;

/**
 * The section heading shared by the library sidebar and the file manager: a label on the left and
 * flat icon actions on the right.
 */
public final class ARXSectionHeader extends JPanel implements ComponentHelper<ARXSectionHeader> {

    public ARXSectionHeader(String title, List<? extends Supplier<? extends AbstractButton>> actions) {
        this(title, null, actions);
    }

    public ARXSectionHeader(String title, Component detail, List<? extends Supplier<? extends AbstractButton>> actions) {
        // The heading takes every spare pixel and the buttons keep their preferred size at the far
        // right; without the fill the grid would stay as narrow as its content and centre the pair.
        // aligny keeps the row on the centre line when the host makes the header taller than its
        // preferred height, the same way a horizontal ARXFlexPanel behaves. The vertical insets
        // give the heading air above and below, so it does not crowd the list underneath.
        // A plain JPanel would paint the look-and-feel's Panel.background, which differs from the
        // navigation surface in dark mode. Let the hosting section supply the colour instead.
        setOpaque(false);
        setLayout(new MigLayout("insets 0 0 6 0, gap 0, fillx, aligny center, hideMode 3"));

        ARXFlexPanel heading = new ARXFlexPanel();
        ARXLabel label = new ARXLabel(title).font(uiFont(FONT_SECTION, Font.BOLD, 11)).color(TEXT_MUTED);
        heading.add(label);
        if (detail != null) {
            heading.add(detail);
        }
        add(heading, "growx, pushx");

        ARXFlexPanel buttons = new ARXFlexPanel();
        for (var action : actions) {
            AbstractButton button = action.get();
            button.setFont(uiFont(FONT_LABEL, Font.PLAIN, 13));
            buttons.add(button);
        }
        add(buttons);
        InspectorSupport.register(this);
    }

    private static Font uiFont(String key, int style, int size) {
        Object value = UIManager.get(key);
        return value instanceof Font chosen ? chosen : new Font(Font.DIALOG, style, size);
    }
}
