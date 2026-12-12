/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.task;

/** The lifecycle of a {@link Task}. */
public enum TaskState {
    /** Submitted but not started yet. */
    PENDING,
    /** Running on a worker thread. */
    RUNNING,
    /** Cancellation was requested; the task stops at its next checkpoint. */
    CANCELLING,
    /** Finished without an error. */
    SUCCEEDED,
    /** Finished with an error. */
    FAILED,
    /** Stopped before completing its work. */
    CANCELLED;

    /** @return true once no further state change is expected */
    public boolean isTerminal() {
        return this == SUCCEEDED || this == FAILED || this == CANCELLED;
    }

    /** @return true while the task occupies a worker or is waiting to run */
    public boolean isActive() {
        return this == PENDING || this == RUNNING || this == CANCELLING;
    }
}
