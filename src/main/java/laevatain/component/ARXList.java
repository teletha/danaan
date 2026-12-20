/*
 * Copyright (C) 2026 Nameless Production Committee
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          http://opensource.org/licenses/mit-license.php
 */
package laevatain.component;

import javax.swing.JList;
import javax.swing.ListModel;

import laevatain.api.ComponentHelper;
import laevatain.util.InspectorSupport;

/**
 * A {@link JList} with the fluent ARX helper API. It keeps every Swing default, so hosts which paint
 * their own rows can replace a plain list without changing its behaviour.
 *
 * @param <E> the element type shown by the list
 */
public class ARXList<E> extends JList<E> implements ComponentHelper<ARXList<E>> {
    public ARXList() {
        super();
        InspectorSupport.register(this);
    }

    public ARXList(ListModel<E> model) {
        super(model);
        InspectorSupport.register(this);
    }

    public ARXList(E[] elements) {
        super(elements);
        InspectorSupport.register(this);
    }

    /** Selects a row by position. */
    public ARXList<E> selectedIndex(int index) {
        setSelectedIndex(index);
        return this;
    }

    /** Selects rows by position, according to the list's selection mode. */
    public ARXList<E> selectedIndices(int... indices) {
        setSelectedIndices(indices);
        return this;
    }

    /** Selects a row by value and optionally scrolls it into view. */
    public ARXList<E> selectedValue(E item, boolean scroll) {
        setSelectedValue(item, scroll);
        return this;
    }
}
