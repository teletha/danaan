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
import javax.swing.JLabel;
import javax.swing.SwingConstants;

import kiss.I;
import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ComponentHelper;
import laevatain.api.LabelHelper;
import laevatain.api.LiveTextHelper;
import laevatain.util.InspectorSupport;

/**
 * A label whose caption can follow a {@link Variable}, e.g. the value returned by
 * {@link I#translate(String, Object...)}. Assigning a new variable replaces the previous
 * subscription, so
 * the caption stays in sync when the interface language changes.
 */
public class ARXLabel extends JLabel implements ComponentHelper<ARXLabel>, LabelHelper<ARXLabel>, LiveTextHelper<ARXLabel> {

    private final ARXTextBinding textBinding = new ARXTextBinding();

    private final ARXTextBinding tipBinding = new ARXTextBinding();

    public ARXLabel() {
        this((String) null);
        InspectorSupport.register(this);
    }

    public ARXLabel(String text) {
        super(text);
        InspectorSupport.register(this);
    }

    public ARXLabel(Variable<String> text) {
        super(ARXTextBinding.get(text));
        setText(text);
        InspectorSupport.register(this);
    }

    public ARXLabel(Icon icon) {
        super(icon);
        InspectorSupport.register(this);
    }

    public ARXLabel(Icon icon, int horizontalAlignment) {
        super(icon, horizontalAlignment);
        InspectorSupport.register(this);
    }

    public ARXLabel(String text, int horizontalAlignment) {
        super(text, horizontalAlignment);
        InspectorSupport.register(this);
    }

    public ARXLabel(Variable<String> text, int horizontalAlignment) {
        super(ARXTextBinding.get(text), horizontalAlignment);
        setText(text);
        InspectorSupport.register(this);
    }

    public ARXLabel(String text, Icon icon, int horizontalAlignment) {
        super(text, icon, horizontalAlignment);
        InspectorSupport.register(this);
    }

    public ARXLabel(Variable<String> text, Icon icon, int horizontalAlignment) {
        super(ARXTextBinding.get(text), icon, horizontalAlignment);
        setText(text);
        InspectorSupport.register(this);
    }

    /** Binds the caption to a live value; passing null clears the caption. */
    @Override
    public void setText(Variable<String> text) {
        textBinding.bindOrClear(text, super::setText);
    }

    /** Binds the tooltip to a live value; passing null clears it. */
    public void setToolTipText(Variable<String> text) {
        tipBinding.bindOrClear(text, super::setToolTipText);
    }

    /** Follows a live tooltip value. Null clears the tooltip and binding. */
    public ARXLabel bindTooltip(Variable<String> text) {
        setToolTipText(text);
        return this;
    }

    /** Convenience for the common left-aligned caption. */
    public static ARXLabel of(Variable<String> text) {
        return new ARXLabel(text, SwingConstants.LEFT);
    }
}
