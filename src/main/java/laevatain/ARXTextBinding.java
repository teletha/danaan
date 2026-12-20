/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain;

import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import kiss.Disposable;
import kiss.Variable;

/**
 * Keeps one live text subscription for a component. Rebinding disposes the previous observer, so a
 * component can switch sources - for example when its language changes - without leaking or being
 * written by two translations at once.
 */
public final class ARXTextBinding {

    private Disposable current;

    private long revision;

    /** Points the setter at {@code value} now and on every later change. */
    public void bind(Variable<String> value, Consumer<String> setter) {
        long binding = ++revision;
        if (current != null) {
            current.dispose();
            current = null;
        }
        if (value != null) {
            Disposable subscription = onEDT(value, text -> {
                // An update may already be queued on the EDT when the source is replaced.
                if (binding == revision) {
                    setter.accept(text);
                }
            });
            if (binding == revision) {
                current = subscription;
            } else {
                subscription.dispose();
            }
        }
    }

    /** Replaces the binding and explicitly clears the displayed value when there is no new source. */
    public void bindOrClear(Variable<String> value, Consumer<String> setter) {
        bind(value, setter);
        if (value == null) {
            setter.accept(null);
        }
    }

    /**
     * Subscribes a Swing setter to a live text variable. Translations can resolve on a background
     * thread, so a change which arrives away from the EDT is handed over before the component is
     * touched. A change which already arrives on the EDT is applied immediately.
     */
    public static Disposable onEDT(Variable<String> value, Consumer<String> setter) {
        return onChange(value, setter);
    }

    /**
     * Subscribes any Swing setter to a live variable, applying the current value at once and handing
     * later changes arriving off the EDT over to it.
     */
    public static <V> Disposable onChange(Variable<V> value, Consumer<V> setter) {
        if (value == null) {
            return null;
        }
        return value.observing().to(item -> {
            if (SwingUtilities.isEventDispatchThread()) {
                setter.accept(item);
            } else {
                SwingUtilities.invokeLater(() -> setter.accept(item));
            }
        });
    }

    /** The current wording, or null while nothing is bound. */
    public static String get(Variable<String> value) {
        return value == null ? null : value.get();
    }

}
