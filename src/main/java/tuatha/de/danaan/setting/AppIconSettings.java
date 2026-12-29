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

import laevatain.preference.Preferences;

/** The persisted main window and taskbar icon design. */
public final class AppIconSettings extends Preferences {

    public final Preference<String> icon = initialize("square");

    public static AppIconSettings get() {
        return Preferences.of(AppIconSettings.class);
    }
}
