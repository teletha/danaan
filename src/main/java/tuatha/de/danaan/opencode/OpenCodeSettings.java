/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import laevatain.preference.Preferences;

/** Local preferences of the OpenCode activity. */
public class OpenCodeSettings extends Preferences {

    public static OpenCodeSettings get() {
        return Preferences.of(OpenCodeSettings.class);
    }

    /** Whether the session list shows sessions from every folder instead of the active folder. */
    public final Preference<Boolean> allDirectories = initialize(false)
            .label("Show sessions from all folders")
            .description("List every OpenCode session on the server instead of only the active folder.")
            .keywords("opencode", "session", "folder", "directory");

    /** A JSON object mapping each normalized folder to its last selected session ID. */
    public final Preference<String> lastSessions = initialize("");

    /** The last session selected in the given folder, or null. */
    public String lastSession(Path directory) {
        if (directory == null) {
            return null;
        }
        String id = Json.string(parse(lastSessions.get()), key(directory));
        return id == null || id.isBlank() ? null : id;
    }

    /** Remembers the session shown for a folder. */
    public void rememberSession(Path directory, String sessionId) {
        if (directory == null || sessionId == null || sessionId.isBlank()) {
            return;
        }
        Map<String, Object> values = new LinkedHashMap<>(Json.map(parse(lastSessions.get())));
        if (sessionId.equals(values.put(key(directory), sessionId))) {
            return;
        }
        lastSessions.set(Json.write(values));
    }

    private static Object parse(String text) {
        if (text == null || text.isBlank()) {
            return Map.of();
        }
        try {
            return Json.parse(text);
        } catch (RuntimeException e) {
            return Map.of();
        }
    }

    private static String key(Path directory) {
        return directory.toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT);
    }
}
