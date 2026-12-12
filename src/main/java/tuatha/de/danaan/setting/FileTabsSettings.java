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

/** Persisted pinned folders of the file manager. */
public class FileTabsSettings extends Preferences {

    /** One line per tab: root, display name, custom-name flag, current key, archive and entry. */
    public final Preference<String> tabs = initialize("");

    public final IntPreference selected = initialize(0);

    public static FileTabsSettings get() {
        return Preferences.of(FileTabsSettings.class);
    }
}
