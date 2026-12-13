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

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import laevatain.preference.Preferences;

/** Folders most recently used as a copy/move destination, newest first. */
public class RecentDestinations extends Preferences {

    private static final int MAXIMUM = 8;

    /** One folder per line, newest first. */
    public final Preference<String> recent = initialize("");

    public static RecentDestinations get() {
        return Preferences.of(RecentDestinations.class);
    }

    /** The remembered destinations, newest first, without duplicates. */
    public static List<Path> list() {
        List<Path> folders = new ArrayList<>();
        for (String line : get().recent.get().split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            try {
                Path folder = Path.of(line.strip()).toAbsolutePath().normalize();
                if (!folders.contains(folder)) {
                    folders.add(folder);
                }
            } catch (InvalidPathException ignored) {
                // A stale or platform-specific path simply drops out of the list.
            }
        }
        return folders;
    }

    /** Moves {@code folder} to the front of the recent destinations. */
    public static void remember(Path folder) {
        if (folder == null) {
            return;
        }
        Path normalized = folder.toAbsolutePath().normalize();
        List<Path> folders = new ArrayList<>();
        folders.add(normalized);
        for (Path existing : list()) {
            if (!existing.equals(normalized) && folders.size() < MAXIMUM) {
                folders.add(existing);
            }
        }
        StringBuilder text = new StringBuilder();
        for (Path path : folders) {
            text.append(path).append('\n');
        }
        get().recent.set(text.toString());
    }
}
