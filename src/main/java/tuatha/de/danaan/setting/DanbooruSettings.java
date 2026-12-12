/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import laevatain.preference.Preferences;
import tuatha.de.danaan.media.DanbooruImporter;

/** Where pictures collected from Danbooru are stored, and how far each collection has progressed. */
public class DanbooruSettings extends Preferences {

    /** Root folder; downloads go into {@code <root>/danbooru/<tag>}. */
    public final Preference<String> libraryFolder = initialize(Path.of(System.getProperty("user.home"), "Pictures").toString())
            .label("Danbooru library folder")
            .description("Root folder for pictures collected from Danbooru.")
            .keywords("danbooru", "library", "folder", "download", "image");

    /** One {@code folderName<TAB>originalTag} line, so a folder can suggest the tag it came from. */
    public final Preference<String> tags = initialize("")
            .label("Danbooru tags")
            .description("Original search tag for each collected folder name.")
            .keywords("danbooru", "tag", "folder");

    public static DanbooruSettings get() {
        return Preferences.of(DanbooruSettings.class);
    }

    public record Queued(String tag, String ratingCode, int count) {
    }

    /** Pending Danbooru collections, one {@code tag<TAB>rating<TAB>count} line each, in order. */
    public final Preference<String> queue = initialize("")
            .label("Danbooru queue")
            .description("Collections waiting to run, resumed after a restart.")
            .keywords("danbooru", "queue", "pending");

    /** Adds one collection to the end of the persisted queue. */
    public static synchronized void enqueue(String tag, String ratingCode, int count) {
        String value = tag.trim();
        if (value.isEmpty()) {
            return;
        }
        String line = value + "\t" + (ratingCode == null ? "" : ratingCode) + "\t" + count;
        String stored = get().queue.get();
        get().queue.set(stored == null || stored.isBlank() ? line : stored + "\n" + line);
    }

    /** Returns the pending collections in order. */
    public static synchronized List<Queued> queued() {
        List<Queued> result = new ArrayList<>();
        String stored = get().queue.get();
        if (stored == null || stored.isBlank()) {
            return result;
        }
        for (String line : stored.split("\\R")) {
            String[] parts = line.split("\t", -1);
            if (parts.length < 3) {
                continue;
            }
            try {
                result.add(new Queued(parts[0], parts[1], Integer.parseInt(parts[2].trim())));
            } catch (NumberFormatException ignored) {
                // A corrupt line is skipped rather than blocking the remaining queue.
            }
        }
        return result;
    }

    /** Removes and returns the first pending collection, or null when the queue is empty. */
    public static synchronized Queued dequeue() {
        List<Queued> jobs = queued();
        if (jobs.isEmpty()) {
            return null;
        }
        List<String> remaining = new ArrayList<>();
        String stored = get().queue.get();
        String[] lines = stored.split("\\R");
        int skip = 1;
        for (String line : lines) {
            if (skip > 0) {
                skip--;
                continue;
            }
            if (!line.isBlank()) {
                remaining.add(line);
            }
        }
        get().queue.set(String.join("\n", remaining));
        return jobs.get(0);
    }

    /** One {@code tag<TAB>rating<TAB>count} line for the collection interrupted by a restart. */
    public final Preference<String> active = initialize("")
            .label("Danbooru active collection")
            .description("Collection resumed on the next start if Danaan exits before it finishes.")
            .keywords("danbooru", "active", "resume", "restart");

    /** Remembers the collection currently running. */
    public static synchronized void setActive(String tag, String ratingCode, int count) {
        get().active.set(tag.trim() + "\t" + (ratingCode == null ? "" : ratingCode) + "\t" + count);
    }

    /** Returns the interrupted collection, or null when none is pending. */
    public static synchronized Queued active() {
        return parseOne(get().active.get());
    }

    /** Clears the active collection once it has finished or been cancelled. */
    public static synchronized void clearActive() {
        get().active.set("");
    }

    private static Queued parseOne(String stored) {
        if (stored == null || stored.isBlank()) {
            return null;
        }
        String[] parts = stored.trim().split("\t", -1);
        if (parts.length < 3) {
            return null;
        }
        try {
            return new Queued(parts[0], parts[1], Integer.parseInt(parts[2].trim()));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /** Remembers the original tag for the folder it will be stored in. */
    public static synchronized void rememberTag(String tag) {
        if (tag == null || tag.isBlank()) {
            return;
        }
        String key = DanbooruImporter.safeTag(tag);
        String value = tag.trim();
        List<String> lines = new ArrayList<>();
        String stored = get().tags.get();
        if (stored != null) {
            for (String line : stored.split("\\R")) {
                if (line.isBlank() || line.startsWith(key + "\t")) {
                    continue;
                }
                lines.add(line);
            }
        }
        lines.add(key + "\t" + value);
        get().tags.set(String.join("\n", lines));
    }

    /** Returns the original tag for a collected folder name, or null when it was never recorded. */
    public static synchronized String originalTag(String folderName) {
        String key = DanbooruImporter.safeTag(folderName);
        String stored = get().tags.get();
        if (stored == null || stored.isBlank()) {
            return null;
        }
        for (String line : stored.split("\\R")) {
            String[] parts = line.split("\t", -1);
            if (parts.length == 2 && parts[0].equals(key)) {
                return parts[1];
            }
        }
        return null;
    }
}
