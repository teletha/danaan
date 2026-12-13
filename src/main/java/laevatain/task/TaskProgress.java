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

/**
 * A progress snapshot: {@code done} units of {@code total}, a human readable status, the entry
 * currently being processed, an optional trailing figure, and optional elapsed/remaining times.
 * Keeping these apart lets every view lay them out independently.
 */
public record TaskProgress(long done, long total, String message, String item, String secondary, String elapsed,
        String remaining) {

    /** The initial state of every task, where the amount of work is not known yet. */
    public static final TaskProgress INDETERMINATE = new TaskProgress(0, -1, null);

    public TaskProgress {
        item = blankToNull(item);
        secondary = blankToNull(secondary);
        elapsed = blankToNull(elapsed);
        remaining = blankToNull(remaining);
    }

    /** Creates a snapshot without a current item or trailing figure. */
    public TaskProgress(long done, long total, String message) {
        this(done, total, message, null, null, null, null);
    }

    /** Creates a snapshot with a current item but no trailing figure. */
    public TaskProgress(long done, long total, String message, String item) {
        this(done, total, message, item, null, null, null);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    /** @return true when the total is unknown and a progress bar should be indeterminate */
    public boolean indeterminate() {
        return total <= 0;
    }

    /** @return the completion percentage in {@code 0..100}, or -1 when indeterminate */
    public int percent() {
        if (indeterminate()) {
            return -1;
        }
        return (int) Math.clamp(Math.round(done * 100d / total), 0, 100);
    }

    /** @return the completion ratio in {@code 0..1}, or 0 when indeterminate */
    public double fraction() {
        return indeterminate() ? 0 : Math.clamp((double) done / total, 0, 1);
    }

    /** @return a copy with the given status message */
    public TaskProgress withMessage(String text) {
        return new TaskProgress(done, total, text, item, secondary, elapsed, remaining);
    }

    /** @return a copy with the given current item, or without one when {@code value} is blank */
    public TaskProgress withItem(String value) {
        return new TaskProgress(done, total, message, value, secondary, elapsed, remaining);
    }

    /** @return a copy with the given trailing figure, or without one when {@code value} is blank */
    public TaskProgress withSecondary(String value) {
        return new TaskProgress(done, total, message, item, value, elapsed, remaining);
    }

    /** @return a copy with the given elapsed-time figure, or without one when {@code value} is blank */
    public TaskProgress withElapsed(String value) {
        return new TaskProgress(done, total, message, item, secondary, value, remaining);
    }

    /** @return a copy with the given remaining-time figure, or without one when {@code value} is blank */
    public TaskProgress withRemaining(String value) {
        return new TaskProgress(done, total, message, item, secondary, elapsed, value);
    }

    /** @return the status message, never null */
    public String status() {
        return message == null ? "" : message;
    }

    /** @return the current item, or an empty string when nothing is being processed */
    public String currentItem() {
        return item == null ? "" : item;
    }

    /** @return the trailing figure, or an empty string when there is none */
    public String currentSecondary() {
        return secondary == null ? "" : secondary;
    }

    /** @return the elapsed-time figure, or an empty string when there is none */
    public String currentElapsed() {
        return elapsed == null ? "" : elapsed;
    }

    /** @return the remaining-time figure, or an empty string when there is none */
    public String currentRemaining() {
        return remaining == null ? "" : remaining;
    }
}
