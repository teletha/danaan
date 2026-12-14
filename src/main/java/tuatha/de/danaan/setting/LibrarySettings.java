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

import laevatain.preference.Labeled;
import laevatain.preference.Preferences;

/** Library preferences shared by the settings page and the photo grid. */
public class LibrarySettings extends Preferences {

    /** What deleting photos from the grid does with the original files. */
    public enum DeleteMode implements Labeled {
        LIBRARY("Remove from library only"), DISK("Delete from disk");

        private final String label;

        DeleteMode(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }

        /** Whether this mode also deletes the original files. */
        public boolean deletesFromDisk() {
            return this == DISK;
        }
    }

    /** Whether removing photos from the library or deleting them from disk asks first. */
    public final Preference<Boolean> confirmDelete = initialize(true)
            .label("Confirm before deleting photos")
            .description("Ask for confirmation when photos are removed from the library or deleted from disk.")
            .keywords("delete", "deletion", "confirm", "confirmation", "photo", "grid", "library", "disk");

    /** What a confirmed deletion does, and what the next dialog opens with. */
    public final Preference<DeleteMode> deleteMode = initialize(DeleteMode.LIBRARY)
            .label("Delete mode")
            .description("Choose whether deleting photos keeps the original files on disk.")
            .keywords("delete", "deletion", "mode", "library", "disk", "files", "photo", "grid");

    /** Returns the shared, restored settings instance. */
    public static LibrarySettings get() {
        return Preferences.of(LibrarySettings.class);
    }

    /** Whether photo deletions from the grid must be confirmed first. */
    public static boolean confirmDelete() {
        return get().confirmDelete.get();
    }

    /** What a delete does, and what the next confirmation opens with. */
    public static DeleteMode deleteMode() {
        return get().deleteMode.get();
    }

    /** Remembers the mode confirmed in the delete dialog for the next one. */
    public static void deleteMode(DeleteMode mode) {
        get().deleteMode.set(mode == null ? DeleteMode.LIBRARY : mode);
    }
}
