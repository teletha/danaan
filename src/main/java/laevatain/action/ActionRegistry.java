/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.action;

import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import javax.swing.JComponent;

import kiss.Variable;

/** Connects an application's action catalog, shortcut settings and Swing registrations. */
public final class ActionRegistry<A extends ActionDefinition> {

    private final ShortcutSettings<A> shortcuts;

    private final ActionPresentation<A> presentation;

    private final Set<ActionBindings<A>> bindings = Collections.newSetFromMap(new WeakHashMap<>());

    /** The application supplies the value used to restore and persist shortcut overrides. */
    public ActionRegistry(List<A> actions, Variable<String> storedShortcuts) {
        shortcuts = new ShortcutSettings<>(actions, storedShortcuts);
        presentation = new ActionPresentation<>(shortcuts);
        shortcuts.onChange(() -> {
            List.copyOf(bindings).forEach(ActionBindings::rebind);
            presentation.refresh();
        });
    }

    public ShortcutSettings<A> shortcuts() {
        return shortcuts;
    }

    public ActionPresentation<A> presentation() {
        return presentation;
    }

    /** Registers handlers on a Swing component using its focus condition and active-state check. */
    public ActionBindings<A> on(JComponent component, ActionScope scope, int condition, BooleanSupplier active) {
        ActionBindings<A> target = new ActionBindings<>(shortcuts, component, scope, condition, active);
        bindings.add(target);
        return target;
    }
}
