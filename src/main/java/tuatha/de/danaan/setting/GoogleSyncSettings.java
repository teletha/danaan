/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting;

import java.nio.file.Path;

import laevatain.preference.Preferences;

/** Device-local permissions for Google Drive synchronization. */
public final class GoogleSyncSettings extends Preferences {

    public final Preference<Boolean> syncBackgroundImages = initialize(false)
            .label("Sync console background images")
            .description("Upload this device's console background images to your Google Drive when settings sync is enabled.");

    public static GoogleSyncSettings get() {
        return of(GoogleSyncSettings.class);
    }

    @Override
    public Path locate() {
        // A settings backup from another device must not grant permission to upload local files.
        return directory().resolve("settings-sync").resolve("options.json");
    }
}
