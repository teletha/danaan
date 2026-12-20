/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.api;

import javax.swing.JComponent;

import kiss.Variable;

/** Fluent access to the text binding supported by a component, separate from a plain caption. */
public interface LiveTextHelper<C extends JComponent> {

    void setText(Variable<String> text);

    /** Follows a live text value, replacing the previous binding. Null clears the text and binding. */
    @SuppressWarnings("unchecked")
    default C bindText(Variable<String> text) {
        setText(text);
        return (C) this;
    }
}
