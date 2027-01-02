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

import java.time.Duration;

/** Retention rules for automatically removing old OpenCode sessions. */
public final class SessionRetention {

    /** Sessions whose last activity is older than this are removed automatically by default. */
    public static final int DEFAULT_RETENTION_DAYS = 60;

    private SessionRetention() {
    }

    /** Whether the session's last update (or creation when never updated) predates the retention window. */
    public static boolean isExpired(SessionInfo session, long now) {
        return isExpired(session, now, DEFAULT_RETENTION_DAYS);
    }

    /** Whether the session predates the retention window of the given number of days. */
    public static boolean isExpired(SessionInfo session, long now, int retentionDays) {
        if (session == null) {
            return false;
        }
        long timestamp = session.updated() > 0 ? session.updated() : session.created();
        return timestamp > 0 && timestamp < now - Duration.ofDays(retentionDays).toMillis();
    }
}
