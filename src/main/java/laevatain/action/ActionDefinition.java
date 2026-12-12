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

import java.util.Arrays;
import java.util.List;

import javax.swing.KeyStroke;

/** Metadata supplied by the application for each action it registers. */
public interface ActionDefinition {

    /** Stable identifier used in saved shortcuts. Semicolons and equals signs are reserved. */
    String id();

    /** Source text for translation. */
    String label();

    /** Source text for the action's category. */
    String categoryLabel();

    ActionScope surface();

    List<KeyStroke> defaultShortcuts();

    /** Parses Swing keystroke descriptions in their preferred order. */
    static List<KeyStroke> keys(String... descriptions) {
        return Arrays.stream(descriptions).map(description -> {
            KeyStroke key = KeyStroke.getKeyStroke(description);
            if (key == null) {
                throw new IllegalArgumentException("Invalid shortcut: " + description);
            }
            return key;
        }).toList();
    }
}
