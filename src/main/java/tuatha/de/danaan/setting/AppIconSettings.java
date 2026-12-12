/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting;

import java.util.LinkedHashMap;
import java.util.Map;

import laevatain.preference.Preferences;
import laevatain.preference.Preferences.Preference;
import tuatha.de.danaan.AppIcon;

/** The persisted window and taskbar icon design. */
public class AppIconSettings extends Preferences {

    public final Preference<String> icon = initialize("square")
            .label("App icon")
            .description("Choose the icon shown in the window and taskbar.")
            .keywords("app", "icon", "taskbar", "window")
            .options(options());

    AppIconSettings() {
        title("Appearance");
        description("Choose how the application is coloured.");
    }

    private static Map<String, String> options() {
        Map<String, String> values = new LinkedHashMap<>();
        for (AppIcon icon : AppIcon.values()) {
            values.put(icon.id(), icon.label());
        }
        return values;
    }

    public static AppIconSettings get() {
        return Preferences.of(AppIconSettings.class);
    }
}
