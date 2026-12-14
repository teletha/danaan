/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class LibrarySettingsTest {

    @Test
    void deleteConfirmationIsOnByDefault() {
        assertTrue(LibrarySettings.get().confirmDelete.defaultValue());
    }

    @Test
    void deleteConfirmationFollowsTheSavedPreference() {
        LibrarySettings settings = LibrarySettings.get();
        boolean original = settings.confirmDelete.get();
        try {
            settings.confirmDelete.set(false);
            assertEquals(false, LibrarySettings.confirmDelete());

            settings.confirmDelete.set(true);
            assertTrue(LibrarySettings.confirmDelete());
        } finally {
            settings.confirmDelete.set(original);
        }
    }

    @Test
    void deleteModeDefaultsToLibraryAndRemembersTheLastChoice() {
        LibrarySettings.DeleteMode original = LibrarySettings.deleteMode();
        try {
            assertEquals(LibrarySettings.DeleteMode.LIBRARY, LibrarySettings.get().deleteMode.defaultValue());

            LibrarySettings.deleteMode(LibrarySettings.DeleteMode.DISK);
            assertEquals(LibrarySettings.DeleteMode.DISK, LibrarySettings.deleteMode());

            LibrarySettings.deleteMode(LibrarySettings.DeleteMode.LIBRARY);
            assertEquals(LibrarySettings.DeleteMode.LIBRARY, LibrarySettings.deleteMode());

            LibrarySettings.deleteMode(null);
            assertEquals(LibrarySettings.DeleteMode.LIBRARY, LibrarySettings.deleteMode());
        } finally {
            LibrarySettings.deleteMode(original);
        }
    }
}
