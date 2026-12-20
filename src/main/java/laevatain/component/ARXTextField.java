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

import java.awt.Dimension;

import javax.swing.JTextField;

import kiss.Variable;
import laevatain.ARXTextBinding;
import laevatain.api.ComponentHelper;
import laevatain.api.LiveTextHelper;
import laevatain.api.TextHelper;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;

/**
 * A text field whose contents can follow a {@link Variable}. Useful for values which are edited in
 * place and also change elsewhere, such as the current name of a folder.
 */
public final class ARXTextField extends JTextField
        implements ComponentHelper<ARXTextField>, TextHelper<ARXTextField>, LiveTextHelper<ARXTextField> {

    private final ARXTextBinding textBinding = new ARXTextBinding();

    public ARXTextField() {
        super();
        init();
    }

    public ARXTextField(String text) {
        super(text);
        init();
    }

    public ARXTextField(Variable<String> text) {
        super(ARXTextBinding.get(text));
        setText(text);
        init();
    }

    public ARXTextField(int columns) {
        super(columns);
        init();
    }

    public ARXTextField(String text, int columns) {
        super(text, columns);
        init();
    }

    public ARXTextField(Variable<String> text, int columns) {
        super(ARXTextBinding.get(text), columns);
        setText(text);
        init();
    }

    private void init() {
        suppressEmptyDeleteBeep();
        InspectorSupport.register(this);
    }

    /**
     * Uses the button height by default so the field lines up with the controls around it. An
     * explicit size set by the caller still wins.
     */
    @Override
    public Dimension getPreferredSize() {
        return Theme.withButtonHeight(super.getPreferredSize(), isPreferredSizeSet(), getFont());
    }

    @Override
    public Dimension getMinimumSize() {
        return Theme.withButtonHeight(super.getMinimumSize(), isMinimumSizeSet(), getFont());
    }

    /** Binds the field contents to a live value; passing null clears the field. */
    @Override
    public void setText(Variable<String> text) {
        textBinding.bindOrClear(text, super::setText);
    }
}
