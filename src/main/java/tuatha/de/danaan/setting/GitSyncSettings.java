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

import java.nio.file.Files;
import java.nio.file.Path;

import laevatain.preference.Preferences;

/** Persisted preferences for the background Git synchronizer. */
public class GitSyncSettings extends Preferences {

    /** Periodic synchronization is opt-in and also runs once at startup. */
    public final Preference<Boolean> enabled = initialize(false)
            .label("Scheduled Git sync")
            .description("Commit local changes, merge the remote and push on an interval.")
            .keywords("git", "sync", "commit", "push", "repository", "automatic");

    /** Hours between automatic synchronization passes. */
    public final Preference<Integer> intervalHours = initialize(1)
            .label("Sync interval (hours)")
            .description("How often repositories are committed, merged and pushed.")
            .keywords("git", "sync", "interval", "hours", "schedule");

    /** The folder whose direct children are Git repositories. */
    public final Preference<String> root = initialize(defaultRoot())
            .label("Repository folder")
            .description("Folder whose direct subfolders are Git repositories.")
            .keywords("git", "repository", "repositories", "folder", "root", "development");

    public static GitSyncSettings get() {
        return Preferences.of(GitSyncSettings.class);
    }

    /** A convenient starting point, without making a missing path a hard requirement. */
    private static String defaultRoot() {
        Path development = Path.of("D:\\Development");
        if (Files.isDirectory(development)) {
            return development.toString();
        }
        Path home = Path.of(System.getProperty("user.home"), "Development");
        return Files.isDirectory(home) ? home.toString() : "";
    }
}
