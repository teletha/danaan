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

import javax.swing.JMenu;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ButtonHelper;
import laevatain.api.ComponentHelper;
import laevatain.api.LiveTextHelper;
import laevatain.util.InspectorSupport;

/**
 * A menu whose caption can follow a {@link Variable}, mirroring {@link ARXMenuItem}.
 */
public final class ARXMenu extends JMenu implements ComponentHelper<ARXMenu>, ButtonHelper<ARXMenu>, LiveTextHelper<ARXMenu> {

    private final ARXTextBinding textBinding = new ARXTextBinding();

    public ARXMenu() {
        this((String) null);
        InspectorSupport.register(this);
    }

    public ARXMenu(String text) {
        super(text);
        InspectorSupport.register(this);
    }

    public ARXMenu(Variable<String> text) {
        super(ARXTextBinding.get(text));
        setText(text);
        InspectorSupport.register(this);
    }

    public ARXMenu(String text, boolean tearOff) {
        super(text, tearOff);
        InspectorSupport.register(this);
    }

    public ARXMenu(Variable<String> text, boolean tearOff) {
        super(ARXTextBinding.get(text), tearOff);
        setText(text);
        InspectorSupport.register(this);
    }

    /** Binds the caption to a live value; passing null clears it. */
    @Override
    public void setText(Variable<String> text) {
        textBinding.bindOrClear(text, super::setText);
    }
}
