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

/** Library preferences shared by the settings page and the photo grid. */
public class LibrarySettings extends Preferences {

    /** Whether removing photos from the library or deleting them from disk asks first. */
    public final Preference<Boolean> confirmDelete = initialize(true)
            .label("Confirm before deleting photos")
            .description("Ask for confirmation when photos are removed from the library or deleted from disk.")
            .keywords("delete", "deletion", "confirm", "confirmation", "photo", "grid", "library", "disk");

    /** Returns the shared, restored settings instance. */
    public static LibrarySettings get() {
        return Preferences.of(LibrarySettings.class);
    }

    /** Whether photo deletions from the grid must be confirmed first. */
    public static boolean confirmDelete() {
        return get().confirmDelete.get();
    }
}
