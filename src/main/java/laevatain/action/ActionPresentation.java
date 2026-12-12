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
import java.awt.event.KeyEvent;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JMenuItem;
import javax.swing.KeyStroke;

import kiss.I;
import kiss.Variable;
import laevatain.component.ARXButton;
import laevatain.component.ARXMenuItem;

/** Shared labels and key captions for menus, settings and the viewer help. */
public final class ActionPresentation<A extends ActionDefinition> {

    private final ShortcutSettings<A> shortcuts;

    private final Map<JMenuItem, A> menuItems = new WeakHashMap<>();

    private final Map<JComponent, A> tooltipItems = new WeakHashMap<>();

    ActionPresentation(ShortcutSettings<A> shortcuts) {
        this.shortcuts = shortcuts;
    }

    public JMenuItem menuItem(A action, Runnable handler) {
        return menuItem(action, I.translate(action.label()), null, handler);
    }

    public JMenuItem menuItem(A action, Icon icon, Runnable handler) {
        return menuItem(action, I.translate(action.label()), icon, handler);
    }

    public JMenuItem menuItem(A action, Variable<String> label, Icon icon, Runnable handler) {
        JMenuItem item = new ARXMenuItem(label, icon);
        registerAccelerator(item, action);
        item.addActionListener(event -> handler.run());
        return item;
    }

    /** Creates a fresh button for each placement. Pass a null label for an icon-only button. */
    public Supplier<ARXButton> buttonFactory(A action, Variable<String> label, Icon icon, ARXButton.Variant variant, Runnable handler) {
        return () -> {
            ARXButton button = new ARXButton(label, icon, variant, handler);
            registerTooltip(button, action);
            return button;
        };
    }

    public void registerAccelerator(JMenuItem item, A action) {
        menuItems.put(item, action);
        item.setAccelerator(firstShortcut(action));
    }

    public void registerTooltip(JComponent component, A action) {
        tooltipItems.put(component, action);
        refreshTooltip(component, action);
    }

    public KeyStroke firstShortcut(A action) {
        List<KeyStroke> keys = shortcuts.shortcuts(action);
        return keys.isEmpty() ? null : keys.getFirst();
    }

    public String shortcutText(A action) {
        return shortcutsText(shortcuts.shortcuts(action));
    }

    public String primaryShortcutText(A action) {
        KeyStroke key = firstShortcut(action);
        return key == null ? "" : keyText(key);
    }

    /** Shows the shortcuts for actions that lead to the same outcome for a menu item. */
    @SafeVarargs
    public final String shortcutText(A... actions) {
        return shortcutsText(Arrays.stream(actions)
                .flatMap(action -> shortcuts.shortcuts(action).stream()).distinct().toList());
    }

    public static String shortcutsText(List<KeyStroke> shortcuts) {
        return shortcuts.stream().map(ActionPresentation::keyText).collect(Collectors.joining(" / "));
    }

    public static String keyText(KeyStroke shortcut) {
        String modifiers = InputEvent.getModifiersExText(shortcut.getModifiers());
        String key = KeyEvent.getKeyText(shortcut.getKeyCode());
        return modifiers.isEmpty() ? key : modifiers + "+" + key;
    }

    void refresh() {
        menuItems.forEach((item, action) -> item.setAccelerator(firstShortcut(action)));
        tooltipItems.forEach(this::refreshTooltip);
    }

    private void refreshTooltip(JComponent component, A action) {
        String label = I.translate(action.label()).get();
        String shortcut = shortcutText(action);
        component.setToolTipText(shortcut.isEmpty() ? label : label + " (" + shortcut + ")");
    }
}
