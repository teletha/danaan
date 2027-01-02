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

    /** Days to keep sessions after their last activity before they are removed automatically. */
    public final IntPreference sessionRetentionDays = initialize(SessionRetention.DEFAULT_RETENTION_DAYS)
            .requireBetween(1, 365)
            .label("Session retention (days)")
            .description("Sessions whose last activity is older than this are removed automatically.")
            .keywords("opencode", "session", "retention", "days", "cleanup", "delete", "history");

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
