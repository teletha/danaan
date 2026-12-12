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

import java.awt.event.InputEvent;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;

import kiss.Disposable;
import kiss.Variable;

/** User-defined keyboard shortcuts for actions. Unchanged actions use their catalog defaults. */
public final class ShortcutSettings<A extends ActionDefinition> {

    public record Conflict<A extends ActionDefinition>(KeyStroke shortcut, A action) {
    }

    private final List<A> actions;

    private final Map<String, A> byId;

    private final Variable<String> bindings;

    ShortcutSettings(List<A> actions, Variable<String> bindings) {
        this.actions = List.copyOf(actions);
        this.byId = this.actions.stream().collect(Collectors.toUnmodifiableMap(action -> {
            String id = action.id();
            if (id.isBlank() || id.contains(";") || id.contains("=")) {
                throw new IllegalArgumentException("Invalid action ID: " + id);
            }
            return id;
        }, action -> action));
        this.bindings = bindings;
    }

    public List<A> actions() {
        return actions;
    }

    /** Runs on the Swing event thread after the saved assignments change. */
    public Disposable onChange(Runnable update) {
        return bindings.observe().to(value -> {
            if (SwingUtilities.isEventDispatchThread()) {
                update.run();
            } else {
                SwingUtilities.invokeLater(update);
            }
        });
    }

    void requireRegistered(A action) {
        if (!action.equals(byId.get(action.id()))) {
            throw new IllegalArgumentException("Unregistered action: " + action.id());
        }
    }

    public List<KeyStroke> shortcuts(A action) {
        return resolve(action, overrides());
    }

    public Map<A, List<KeyStroke>> snapshot() {
        Map<A, List<KeyStroke>> overrides = overrides();
        Map<A, List<KeyStroke>> result = new LinkedHashMap<>();
        for (A action : actions) {
            result.put(action, resolve(action, overrides));
        }
        return Map.copyOf(result);
    }

    public Conflict<A> conflict(A action, List<KeyStroke> shortcuts) {
        requireRegistered(action);
        return findConflict(action, shortcuts, overrides());
    }

    /** Saves the entire assignment together, or returns the first conflict without saving. */
    public Conflict<A> setShortcuts(A action, List<KeyStroke> shortcuts) {
        requireRegistered(action);
        if (shortcuts.stream().anyMatch(key -> key == null || key.getKeyCode() <= 0 || key.isOnKeyRelease())) {
            throw new IllegalArgumentException("Shortcuts must use key presses");
        }
        List<KeyStroke> keys = shortcuts.stream().distinct().toList();
        Map<A, List<KeyStroke>> overrides = overrides();
        Conflict<A> conflict = findConflict(action, keys, overrides);
        if (conflict != null) {
            return conflict;
        }
        if (keys.equals(action.defaultShortcuts())) {
            overrides.remove(action);
        } else {
            overrides.put(action, keys);
        }
        save(overrides);
        return null;
    }

    public void resetAll() {
        bindings.set("");
    }

    private List<KeyStroke> resolve(A action, Map<A, List<KeyStroke>> overrides) {
        return overrides.getOrDefault(action, action.defaultShortcuts());
    }

    private Conflict<A> findConflict(A action, List<KeyStroke> shortcuts, Map<A, List<KeyStroke>> overrides) {
        for (A other : actions) {
            if (other.equals(action) || !surfacesOverlap(action.surface(), other.surface())) {
                continue;
            }
            List<KeyStroke> assigned = resolve(other, overrides);
            for (KeyStroke shortcut : shortcuts) {
                if (assigned.contains(shortcut)) {
                    return new Conflict<>(shortcut, other);
                }
            }
        }
        return null;
    }

    private Map<A, List<KeyStroke>> overrides() {
        Map<A, List<KeyStroke>> parsed = new LinkedHashMap<>();
        String encoded = bindings.get();
        if (encoded == null || encoded.isBlank()) {
            return parsed;
        }
        for (String item : encoded.split(";")) {
            int equals = item.indexOf('=');
            if (equals < 1) {
                continue;
            }
            try {
                A action = byId.get(item.substring(0, equals));
                if (action == null) {
                    continue;
                }
                List<KeyStroke> shortcuts = new ArrayList<>();
                String value = item.substring(equals + 1);
                if (!value.isEmpty()) {
                    for (String pair : value.split(",")) {
                        String[] parts = pair.split(":", -1);
                        int code = Integer.parseInt(parts[0]);
                        int modifiers = parts.length == 2 ? Integer.parseInt(parts[1]) : 0;
                        KeyStroke stroke = KeyStroke.getKeyStroke(code, modifiers);
                        if (stroke != null && stroke.getKeyCode() != 0 && !shortcuts.contains(stroke)) {
                            shortcuts.add(stroke);
                        }
                    }
                }
                parsed.put(action, List.copyOf(shortcuts));
            } catch (IllegalArgumentException ignored) {
                // Unknown IDs and malformed entries can occur in preferences from older builds.
            }
        }
        return parsed;
    }

    private void save(Map<A, List<KeyStroke>> all) {
        List<String> items = new ArrayList<>();
        for (A action : actions) {
            List<KeyStroke> shortcuts = all.get(action);
            if (shortcuts == null) {
                continue;
            }
            String value = shortcuts.stream().map(stroke -> stroke.getKeyCode() + ":" + normalizeModifiers(stroke.getModifiers()))
                    .reduce((left, right) -> left + "," + right).orElse("");
            items.add(action.id() + "=" + value);
        }
        bindings.set(String.join(";", items));
    }

    private static int normalizeModifiers(int modifiers) {
        int legacy = InputEvent.SHIFT_MASK | InputEvent.CTRL_MASK | InputEvent.META_MASK | InputEvent.ALT_MASK | InputEvent.ALT_GRAPH_MASK;
        if ((modifiers & legacy) != 0) {
            int normalized = 0;
            if ((modifiers & (InputEvent.SHIFT_MASK | InputEvent.SHIFT_DOWN_MASK)) != 0) {
                normalized |= InputEvent.SHIFT_DOWN_MASK;
            }
            if ((modifiers & (InputEvent.CTRL_MASK | InputEvent.CTRL_DOWN_MASK)) != 0) {
                normalized |= InputEvent.CTRL_DOWN_MASK;
            }
            if ((modifiers & (InputEvent.META_MASK | InputEvent.META_DOWN_MASK)) != 0) {
                normalized |= InputEvent.META_DOWN_MASK;
            }
            if ((modifiers & (InputEvent.ALT_MASK | InputEvent.ALT_DOWN_MASK)) != 0) {
                normalized |= InputEvent.ALT_DOWN_MASK;
            }
            if ((modifiers & (InputEvent.ALT_GRAPH_MASK | InputEvent.ALT_GRAPH_DOWN_MASK)) != 0) {
                normalized |= InputEvent.ALT_GRAPH_DOWN_MASK;
            }
            return normalized;
        }
        return modifiers;
    }

    private static boolean surfacesOverlap(ActionScope left, ActionScope right) {
        return left.equals(right) || left.global() || right.global();
    }
}
