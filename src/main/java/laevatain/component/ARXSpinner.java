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

import java.awt.Component;
import java.awt.Dimension;
import java.awt.KeyboardFocusManager;
import java.awt.event.MouseWheelEvent;

import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingUtilities;

import laevatain.api.ComponentHelper;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;

/**
 * A numeric spinner with a fluent range/step API. The wheel steps the value only while the spinner
 * or its editor has focus; otherwise it scrolls the enclosing pane.
 */
public final class ARXSpinner extends JSpinner implements ComponentHelper<ARXSpinner> {

    public ARXSpinner() {
        this(0);
    }

    public ARXSpinner(Number value) {
        super(model(value));
        InspectorSupport.register(this);
        installWheel(this);
    }

    /** Creates the model with limits wide enough to be replaced by the fluent range API. */
    private static SpinnerNumberModel model(Number value) {
        if (value instanceof Long) {
            return new SpinnerNumberModel(value, Long.MIN_VALUE, Long.MAX_VALUE, 1L);
        }
        if (value instanceof Double || value instanceof Float) {
            return new SpinnerNumberModel(value.doubleValue(), Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, 0.1d);
        }
        return new SpinnerNumberModel(value.intValue(), Integer.MIN_VALUE, Integer.MAX_VALUE, 1);
    }

    private SpinnerNumberModel numbers() {
        return (SpinnerNumberModel) getModel();
    }

    /**
     * Uses the button height by default so the spinner lines up with the controls around it. An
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

    /** Coerces a bound to the value's numeric type, so Integer and Long models never compare mixed types. */
    private Number coerce(Number value) {
        Number current = (Number) numbers().getValue();
        if (current instanceof Long) {
            return value.longValue();
        }
        if (current instanceof Double || current instanceof Float) {
            return value.doubleValue();
        }
        return value.intValue();
    }

    @SuppressWarnings("unchecked")
    private ARXSpinner bound(java.util.function.BiConsumer<SpinnerNumberModel, Comparable> setter, Number value) {
        setter.accept(numbers(), (Comparable) coerce(value));
        return this;
    }

    /** Sets the smallest selectable value. */
    public ARXSpinner min(Number value) {
        return bound(SpinnerNumberModel::setMinimum, value);
    }

    /** Sets the largest selectable value. */
    public ARXSpinner max(Number value) {
        return bound(SpinnerNumberModel::setMaximum, value);
    }

    /** Sets the amount added or removed by one wheel rotation or one arrow click. */
    public ARXSpinner step(Number value) {
        numbers().setStepSize(coerce(value));
        return this;
    }

    /** Sets both bounds, keeping the current step. */
    public ARXSpinner range(Number min, Number max) {
        return min(min).max(max);
    }

    /** Sets both bounds and the step. */
    public ARXSpinner range(Number min, Number max, Number step) {
        return range(min, max).step(step);
    }

    /** Sets the current value. */
    public ARXSpinner value(Number value) {
        numbers().setValue(coerce(value));
        return this;
    }

    public int intValue() {
        return ((Number) getValue()).intValue();
    }

    public long longValue() {
        return ((Number) getValue()).longValue();
    }

    public double doubleValue() {
        return ((Number) getValue()).doubleValue();
    }

    /** Installs the wheel handler on the spinner and on each of its editor's components. */
    private void installWheel(Component component) {
        component.addMouseWheelListener(event -> rotate(event));
        if (component instanceof java.awt.Container container) {
            for (Component child : container.getComponents()) {
                installWheel(child);
            }
        }
    }

    private void rotate(MouseWheelEvent event) {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        if (!isEnabled() || focus == null || !SwingUtilities.isDescendingFrom(focus, this)) {
            JScrollPane scroll = (JScrollPane) SwingUtilities.getAncestorOfClass(JScrollPane.class, this);
            if (scroll != null) {
                scroll.dispatchEvent(SwingUtilities.convertMouseEvent(event.getComponent(), event, scroll));
                event.consume();
            }
            return;
        }
        int rotations = event.getWheelRotation();
        if (rotations == 0) {
            return;
        }
        SpinnerNumberModel model = numbers();
        Number current = (Number) model.getValue();
        double next = current.doubleValue() - ((Number) model.getStepSize()).doubleValue() * rotations;
        Number minimum = (Number) model.getMinimum();
        Number maximum = (Number) model.getMaximum();
        if (!Double.isInfinite(minimum.doubleValue())) {
            next = Math.max(next, minimum.doubleValue());
        }
        if (!Double.isInfinite(maximum.doubleValue())) {
            next = Math.min(next, maximum.doubleValue());
        }
        Number updated = coerce(next);
        if (!updated.equals(current)) {
            model.setValue(updated);
        }
        event.consume();
    }
}
