/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.preference;

import laevatain.util.PeriodicGc;

/** Persisted schedule for the periodic garbage collection run while the application is open. */
public class GcSettings extends Preferences {

    /** Whether the periodic collection runs at all. */
    public final Preference<Boolean> enabled = initialize(true)
            .label("Periodic garbage collection")
            .description("Run garbage collection at a fixed interval while the application is running.")
            .keywords("gc", "garbage", "collection", "memory", "cleanup", "periodic", "collector");

    /** How many minutes pass between two collections. */
    public final IntPreference intervalMinutes = initialize(30).requireBetween(1, 1440)
            .label("GC interval (minutes)")
            .description("How often garbage collection runs while the application is open.")
            .keywords("gc", "garbage", "collection", "interval", "minutes", "memory", "periodic");

    GcSettings() {
        observe().to(event -> PeriodicGc.apply(this));
    }

    /** Returns the shared, restored settings instance. */
    public static GcSettings get() {
        return Preferences.of(GcSettings.class);
    }
}
