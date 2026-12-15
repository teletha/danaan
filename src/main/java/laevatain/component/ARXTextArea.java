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

import javax.swing.JTextArea;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ComponentHelper;
import laevatain.api.TextHelper;
import laevatain.util.InspectorSupport;

/** A multiline text area with the same live text support as {@link ARXTextField}. */
public final class ARXTextArea extends JTextArea implements ComponentHelper<ARXTextArea>, TextHelper<ARXTextArea> {

    private final ARXTextBinding textBinding = new ARXTextBinding();

    public ARXTextArea(int rows, int columns) {
        super(rows, columns);
        suppressEmptyDeleteBeep();
        InspectorSupport.register(this);
    }

    /** Enables line wrapping at word boundaries. */
    public ARXTextArea wrapWords() {
        setLineWrap(true);
        setWrapStyleWord(true);
        return this;
    }

    /** Binds the contents to a live value; passing null clears the area. */
    public void setText(Variable<String> text) {
        textBinding.bind(text, super::setText);
        if (text == null) {
            super.setText(null);
        }
    }
}
