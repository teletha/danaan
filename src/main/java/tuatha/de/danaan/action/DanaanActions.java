/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.action;

import java.nio.file.Path;
import java.util.List;

import laevatain.action.ActionPresentation;
import laevatain.action.ActionRegistry;
import laevatain.action.ShortcutSettings;
import laevatain.preference.Preferences;

/** Registers Danaan's action definitions and connects them to the application's preferences. */
public final class DanaanActions {

    public static final ActionRegistry<ActionId> REGISTRY = new ActionRegistry<>(List
            .of(ActionId.values()), Preferences.of(ShortcutPreferences.class).bindings);

    public static final ShortcutSettings<ActionId> SHORTCUTS = REGISTRY.shortcuts();

    public static final ActionPresentation<ActionId> PRESENTATION = REGISTRY.presentation();

    public static final List<String> SHORTCUT_AREAS = List.of(ActionSurface.APPLICATION.label(), ActionSurface.FILE_MANAGER
            .label(), ActionCategory.LIBRARY.label(), ActionSurface.VIEWER.label());

    private DanaanActions() {
    }

    public static String shortcutArea(ActionId action) {
        return switch (action.surface()) {
        case APPLICATION -> action.category() == ActionCategory.LIBRARY ? ActionCategory.LIBRARY.label() : action.surface().label();
        case LIBRARY, LIBRARY_FOLDER_LIST, LIBRARY_TAG_MANAGER, LIBRARY_INSPECTOR -> ActionCategory.LIBRARY.label();
        case FILE_MANAGER, VIEWER -> action.surface().label();
        };
    }

    private static final class ShortcutPreferences extends Preferences {

        public final Preference<String> bindings = initialize("");

        @Override
        public Path locate() {
            // Keep pre-refactor settings and settings backups readable.
            return directory().resolve("tuatha.de.danaan.setting.ShortcutSettings.json");
        }
    }
}
