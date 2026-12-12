/*
 * Copyright (C) 2026 The DANAAN Development Team
 * Copyright (C) 2026 The DIANA Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.launcher;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import tuatha.de.danaan.util.PathUtil;

/** The frequency and recency of successful launches. */
final class LaunchHistory {

    private static final int MAX_ENTRIES = 500;

    private static final Comparator<Entry> RANK = Comparator.comparingInt(Entry::count)
            .thenComparingLong(Entry::lastUsed).reversed();

    private record Entry(int count, long lastUsed) {
    }

    private final Path file;

    private final Path legacyFile;

    private volatile Map<String, Entry> entries = Map.of();

    LaunchHistory(Path file, Path legacyFile) {
        this.file = file;
        this.legacyFile = legacyFile;
    }

    /** Called on the same worker that records launches. */
    void load() {
        Path source = Files.isRegularFile(file) ? file : legacyFile;
        if (!Files.isRegularFile(source)) {
            return;
        }
        Map<String, Entry> loaded = new HashMap<>();
        try {
            for (String line : Files.readAllLines(source)) {
                String[] fields = line.split("\t", 3);
                if (fields.length == 3) {
                    try {
                        loaded.put(fields[2].toLowerCase(Locale.ROOT),
                                new Entry(Integer.parseInt(fields[0]), Long.parseLong(fields[1])));
                    } catch (NumberFormatException ignored) {
                    }
                }
            }
            entries = Map.copyOf(loaded);
            if (source.equals(legacyFile)) {
                save();
            }
        } catch (IOException e) {
            System.err.println("Launcher history: " + e.getMessage());
        }
    }

    void record(Path path) {
        Map<String, Entry> updated = new HashMap<>(entries);
        updated.compute(PathUtil.key(path), (key, previous) -> new Entry(previous == null ? 1 : previous.count() + 1,
                System.currentTimeMillis()));
        entries = Map.copyOf(updated);
        save();
    }

    Comparator<Path> ranking() {
        Map<String, Entry> snapshot = entries;
        return Comparator.comparing(path -> snapshot.get(PathUtil.key(path)), Comparator.nullsLast(RANK));
    }

    private void save() {
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling("history.tmp");
            Files.write(temporary, entries.entrySet().stream().sorted(Map.Entry.comparingByValue(RANK)).limit(MAX_ENTRIES)
                    .map(item -> item.getValue().count() + "\t" + item.getValue().lastUsed() + "\t" + item.getKey()).toList());
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("Launcher history: " + e.getMessage());
        }
    }
}
