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

import java.awt.event.ActionEvent;
import java.util.List;
import java.util.Objects;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

/**
 * Installs fixed keyboard actions through Swing's input and action maps. Use
 * {@link laevatain.action.ActionBindings} for shortcuts managed by the action catalog.
 */
public interface KeyBindingHelper<C extends JComponent> {

    /** Runs the action when this component has keyboard focus. */
    default C onKeyStroke(KeyStroke stroke, Runnable action) {
        return onKeyStroke(JComponent.WHEN_FOCUSED, stroke, action);
    }

    /** Runs the action under one of Swing's {@code WHEN_*} focus conditions. */
    @SuppressWarnings("unchecked")
    default C onKeyStroke(int condition, KeyStroke stroke, Runnable action) {
        return bind((C) this, condition, stroke, action);
    }

    /**
     * Installs the same binding on a plain Swing component. Rebinding the same stroke and focus
     * condition replaces this helper's previous action without modifying other actions.
     */
    static <C extends JComponent> C bind(C component, int condition, KeyStroke stroke, Runnable action) {
        Objects.requireNonNull(action);
        // Keep the name scoped to this helper and focus condition; Swing actions may share names.
        Object key = List.of(KeyBindingHelper.class, condition, stroke);
        component.getInputMap(condition).put(stroke, key);
        component.getActionMap().put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
        return component;
    }
}
