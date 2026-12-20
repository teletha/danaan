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

import javax.swing.Icon;
import javax.swing.JMenuItem;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ButtonHelper;
import laevatain.api.ComponentHelper;
import laevatain.api.LiveTextHelper;
import laevatain.util.InspectorSupport;

/**
 * A menu item whose caption can follow a {@link Variable}. Menus are built on demand, so a late
 * translation still reaches an item which is already on screen.
 */
public final class ARXMenuItem extends JMenuItem
        implements ComponentHelper<ARXMenuItem>, ButtonHelper<ARXMenuItem>, LiveTextHelper<ARXMenuItem> {

    private final ARXTextBinding textBinding = new ARXTextBinding();

    public ARXMenuItem() {
        this((String) null);
        InspectorSupport.register(this);
    }

    public ARXMenuItem(String text) {
        super(text);
        InspectorSupport.register(this);
    }

    public ARXMenuItem(Variable<String> text) {
        super(ARXTextBinding.get(text));
        setText(text);
        InspectorSupport.register(this);
    }

    public ARXMenuItem(Icon icon) {
        super(icon);
        InspectorSupport.register(this);
    }

    public ARXMenuItem(String text, Icon icon) {
        super(text, icon);
        InspectorSupport.register(this);
    }

    public ARXMenuItem(Variable<String> text, Icon icon) {
        super(ARXTextBinding.get(text), icon);
        setText(text);
        InspectorSupport.register(this);
    }

    /** Binds the caption to a live value; passing null clears it. */
    @Override
    public void setText(Variable<String> text) {
        textBinding.bindOrClear(text, super::setText);
    }
}
