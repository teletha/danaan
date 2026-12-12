/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.util;

import laevatain.preference.Preferences;

/**
 * The user's preference for indexing images inside ZIP and 7z containers.
 * <p>
 * Scanning archives is on by default, so a library which contains photo archives shows their
 * contents on the first run. Turning it off stops new entries from being indexed; the next full
 * scan also removes rows which were indexed from archives previously.
 * </p>
 */
public class ArchiveSettings extends Preferences {

    public final Preference<Boolean> scanArchives = initialize(true)
            .label("Scan images inside compressed files")
            .description("Index photos stored in ZIP and 7z archives.")
            .keywords("zip", "7z", "archive", "compressed", "scan", "photo", "image");

    public static ArchiveSettings get() {
        return Preferences.of(ArchiveSettings.class);
    }

    /** Whether the scanner should look inside compressed files. */
    public static boolean scanArchives() {
        return get().scanArchives.get();
    }

    /** Remembers the choice for this and future sessions. */
    public static void scanArchives(boolean enabled) {
        get().scanArchives.set(enabled);
    }
}
