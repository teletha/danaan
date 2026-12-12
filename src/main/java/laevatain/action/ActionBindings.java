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

import java.awt.event.ActionEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;

import javax.swing.AbstractAction;
import javax.swing.JComponent;
import javax.swing.KeyStroke;

/** Installs catalogued shortcuts on a Swing component and refreshes them when preferences change. */
public final class ActionBindings<A extends ActionDefinition> {

    private static final String CLIENT_PROPERTY = ActionBindings.class.getName();

    private final ShortcutSettings<A> shortcuts;

    private final JComponent component;

    private final ActionScope surface;

    private final int condition;

    private final BooleanSupplier active;

    private final Map<A, Binding> handlers = new LinkedHashMap<>();

    private final Map<A, Map<KeyStroke, Object>> installed = new LinkedHashMap<>();

    ActionBindings(ShortcutSettings<A> shortcuts, JComponent component, ActionScope surface, int condition, BooleanSupplier active) {
        this.shortcuts = shortcuts;
        this.component = component;
        this.surface = surface;
        this.condition = condition;
        this.active = active;
        Object retained = component.getClientProperty(CLIENT_PROPERTY);
        List<ActionBindings<?>> bindings = retained instanceof List<?> existing ? new ArrayList<>(existing.size() + 1) : new ArrayList<>();
        if (retained instanceof List<?> existing) {
            for (Object candidate : existing) {
                if (candidate instanceof ActionBindings<?> binding) {
                    bindings.add(binding);
                }
            }
        }
        bindings.add(this);
        component.putClientProperty(CLIENT_PROPERTY, List.copyOf(bindings));
    }

    public ActionBindings<A> bind(A action, Runnable handler) {
        return bind(action, new Binding(handler, true));
    }

    /** Binds alternatives when a Swing menu accelerator already handles the first shortcut. */
    public ActionBindings<A> bindAlternates(A action, Runnable handler) {
        return bind(action, new Binding(handler, false));
    }

    private ActionBindings<A> bind(A action, Binding binding) {
        shortcuts.requireRegistered(action);
        if (!action.surface().equals(surface)) {
            throw new IllegalArgumentException(action + " belongs to " + action.surface() + ", not " + surface);
        }
        handlers.put(action, binding);
        install(action);
        return this;
    }

    private void install(A action) {
        javax.swing.InputMap input = component.getInputMap(condition);
        installed.getOrDefault(action, Map.of()).forEach((stroke, key) -> {
            if (key == input.get(stroke)) {
                input.remove(stroke);
            }
            component.getActionMap().remove(key);
        });
        List<KeyStroke> keys = shortcuts.shortcuts(action);
        Map<KeyStroke, Object> unique = new LinkedHashMap<>();
        Binding binding = handlers.get(action);
        for (int index = binding.includePrimary() ? 0 : 1; index < keys.size(); index++) {
            KeyStroke shortcut = keys.get(index);
            if (!unique.containsKey(shortcut)) {
                Object key = new Object();
                input.put(shortcut, key);
                component.getActionMap().put(key, new AbstractAction() {
                    @Override
                    public void actionPerformed(ActionEvent event) {
                        if (active.getAsBoolean()) {
                            binding.handler().run();
                        }
                    }
                });
                unique.put(shortcut, key);
            }
        }
        installed.put(action, unique);
    }

    private record Binding(Runnable handler, boolean includePrimary) {
    }

    void rebind() {
        handlers.keySet().forEach(this::install);
    }
}
