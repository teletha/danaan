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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SessionRetentionTest {

    private static final long DAY = 86_400_000L;

    private static final long NOW = 1_800_000_000_000L;

    private static SessionInfo session(long created, long updated) {
        return new SessionInfo("ses", null, "title", null, null, null, created, updated, null);
    }

    @Test
    void expiresSessionsOlderThanSixtyDays() {
        assertTrue(SessionRetention.isExpired(session(NOW - 70 * DAY, NOW - 61 * DAY), NOW));
    }

    @Test
    void keepsSessionsWithinSixtyDays() {
        assertFalse(SessionRetention.isExpired(session(NOW - 90 * DAY, NOW - 60 * DAY), NOW));
        assertFalse(SessionRetention.isExpired(session(NOW - 10 * DAY, NOW - DAY), NOW));
    }

    @Test
    void fallsBackToCreationTimeWhenNeverUpdated() {
        assertTrue(SessionRetention.isExpired(session(NOW - 61 * DAY, 0), NOW));
        assertFalse(SessionRetention.isExpired(session(0, 0), NOW));
        assertFalse(SessionRetention.isExpired(null, NOW));
    }

    @Test
    void usesTheConfiguredRetentionDays() {
        SessionInfo session = session(NOW - 40 * DAY, NOW - 31 * DAY);
        assertTrue(SessionRetention.isExpired(session, NOW, 30));
        assertFalse(SessionRetention.isExpired(session, NOW, 60));
    }
}
