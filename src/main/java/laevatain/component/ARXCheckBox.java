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
import javax.swing.JCheckBox;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ButtonHelper;
import laevatain.api.ComponentHelper;
import laevatain.api.LiveTextHelper;
import laevatain.util.InspectorSupport;

/**
 * A check box whose caption can follow a {@link Variable}, so a translated option keeps its wording
 * when the interface language changes.
 */
public final class ARXCheckBox extends JCheckBox
        implements ComponentHelper<ARXCheckBox>, ButtonHelper<ARXCheckBox>, LiveTextHelper<ARXCheckBox> {

    private final ARXTextBinding textBinding = new ARXTextBinding();

    public ARXCheckBox() {
        this((String) null);
        InspectorSupport.register(this);
    }

    public ARXCheckBox(String text) {
        super(text);
        InspectorSupport.register(this);
    }

    public ARXCheckBox(Variable<String> text) {
        super(ARXTextBinding.get(text));
        setText(text);
        InspectorSupport.register(this);
    }

    public ARXCheckBox(String text, boolean selected) {
        super(text, selected);
        InspectorSupport.register(this);
    }

    public ARXCheckBox(Variable<String> text, boolean selected) {
        super(ARXTextBinding.get(text), selected);
        setText(text);
        InspectorSupport.register(this);
    }

    public ARXCheckBox(Icon icon) {
        super(icon);
        InspectorSupport.register(this);
    }

    public ARXCheckBox(Icon icon, boolean selected) {
        super(icon, selected);
        InspectorSupport.register(this);
    }

    public ARXCheckBox(String text, Icon icon, boolean selected) {
        super(text, icon, selected);
        InspectorSupport.register(this);
    }

    public ARXCheckBox(Variable<String> text, Icon icon, boolean selected) {
        super(ARXTextBinding.get(text), icon, selected);
        setText(text);
        InspectorSupport.register(this);
    }

    /** Binds the caption to a live value; passing null clears it. */
    @Override
    public void setText(Variable<String> text) {
        textBinding.bindOrClear(text, super::setText);
    }
}
