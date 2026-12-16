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

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

import laevatain.preference.GcSettings;

/**
 * Runs {@link System#gc()} at a fixed interval while the application is open.
 * <p>
 * The schedule is driven by {@link GcSettings}: changing the enabled flag or the interval in the
 * settings page reschedules or cancels the next collection immediately. The worker is a daemon
 * thread, so it never keeps the JVM alive after the last window closes.
 * </p>
 */
public final class PeriodicGc {

    /** One daemon thread which only wakes up when a collection is due. */
    private static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor(runnable -> {
        Thread thread = new Thread(runnable, "laevatain-gc");
        thread.setDaemon(true);
        return thread;
    });

    /** The pending collection, or null while the feature is switched off. */
    private static ScheduledFuture<?> task;

    private PeriodicGc() {
    }

    /**
     * Starts the periodic collection from the current settings. Safe to call more than once; the
     * existing schedule is replaced by the latest values.
     */
    public static void install() {
        apply(GcSettings.get());
    }

    /**
     * Re-reads the settings and schedules or cancels the periodic collection accordingly.
     *
     * @param settings the settings to follow, or null to cancel
     */
    public static synchronized void apply(GcSettings settings) {
        if (task != null) {
            task.cancel(false);
            task = null;
        }
        if (settings == null || !Boolean.TRUE.equals(settings.enabled.get())) {
            return;
        }
        long minutes = Math.max(1, settings.intervalMinutes.get());
        task = SCHEDULER.scheduleWithFixedDelay(PeriodicGc::collect, minutes, minutes, TimeUnit.MINUTES);
    }

    /** @return true while a periodic collection is scheduled */
    public static synchronized boolean isScheduled() {
        return task != null && !task.isDone();
    }

    /** Runs one collection on the worker thread. */
    private static void collect() {
        System.gc();
    }
}
