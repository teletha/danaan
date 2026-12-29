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
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Pattern;

import javax.swing.KeyStroke;

import kiss.Variable;
import laevatain.action.ActionPresentation;
import laevatain.action.ActionRegistry;
import laevatain.action.ShortcutSettings;
import laevatain.preference.Preferences;

/** Registers ToyBox's action definitions and connects them to the application's preferences. */
public final class DanaanActions {

    private static final List<ActionId> ACTIONS = List.of(ActionId.values());

    private static final String KEY = "[1-9][0-9]{0,8}(?::[0-9]{1,4})?";

    private static final Pattern KEY_ASSIGNMENT = Pattern.compile("(?:" + KEY + "(?:," + KEY + ")*)?");

    public static final ActionRegistry<ActionId> REGISTRY = new ActionRegistry<>(ACTIONS,
            Preferences.of(ShortcutPreferences.class).bindings);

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

    /** A profile contains only application shortcut overrides, including explicitly removed shortcuts. */
    public static String shortcutProfile() {
        return Objects.toString(Preferences.of(ShortcutPreferences.class).bindings.get(), "");
    }

    public static Map<ActionId, List<KeyStroke>> shortcutProfileSnapshot(String profile) {
        return preview(profile).snapshot();
    }

    public static boolean validShortcutProfile(String profile) {
        if (profile.isEmpty()) {
            return true;
        }
        EnumSet<ActionId> customized = EnumSet.noneOf(ActionId.class);
        try {
            for (String entry : profile.split(";", -1)) {
                String[] assignment = entry.split("=", -1);
                if (assignment.length != 2 || !customized.add(ActionId.valueOf(assignment[0]))
                        || !KEY_ASSIGNMENT.matcher(assignment[1]).matches()) {
                    return false;
                }
            }
        } catch (IllegalArgumentException e) {
            return false;
        }
        ShortcutSettings<ActionId> preview = preview(profile);
        // Default bindings can intentionally overlap. Check only actions customized by the profile.
        return customized.stream().noneMatch(action -> preview.conflict(action, preview.shortcuts(action)) != null);
    }

    public static void applyShortcutProfile(String profile) {
        if (!validShortcutProfile(profile)) {
            throw new IllegalArgumentException("Invalid shortcut profile");
        }
        ShortcutPreferences preferences = Preferences.of(ShortcutPreferences.class);
        preferences.bindings.set(profile);
        preferences.store();
    }

    private static ShortcutSettings<ActionId> preview(String profile) {
        return new ActionRegistry<>(ACTIONS, Variable.of(profile)).shortcuts();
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
