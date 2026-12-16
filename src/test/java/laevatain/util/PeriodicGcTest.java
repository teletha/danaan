/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.util;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import laevatain.preference.GcSettings;

class PeriodicGcTest {

    @Test
    void periodicCollectionFollowsTheSettings() {
        GcSettings settings = GcSettings.get();
        boolean originalEnabled = settings.enabled.get();
        int originalInterval = settings.intervalMinutes.get();
        try {
            settings.enabled.set(true);
            settings.intervalMinutes.set(10);
            PeriodicGc.install();
            assertTrue(PeriodicGc.isScheduled());

            settings.enabled.set(false);
            assertFalse(PeriodicGc.isScheduled());

            settings.enabled.set(true);
            assertTrue(PeriodicGc.isScheduled());
        } finally {
            settings.enabled.set(originalEnabled);
            settings.intervalMinutes.set(originalInterval);
        }
    }

    @Test
    void intervalIsClampedToSensibleMinutes() {
        GcSettings settings = GcSettings.get();
        int original = settings.intervalMinutes.get();
        try {
            settings.intervalMinutes.set(0);
            assertEquals(1, settings.intervalMinutes.get());

            settings.intervalMinutes.set(9999);
            assertEquals(1440, settings.intervalMinutes.get());
        } finally {
            settings.intervalMinutes.set(original);
        }
    }
}
