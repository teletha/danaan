/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.sync;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.sync.GitSyncLog;
import tuatha.de.danaan.sync.GitSyncService.Outcome;
import tuatha.de.danaan.sync.GitSyncService.Report;
import tuatha.de.danaan.sync.GitSyncService.Result;

class GitSyncLogTest {

    @Test
    void roundTripsReportsAndEscapesFields(@TempDir Path directory) throws Exception {
        GitSyncLog log = new GitSyncLog(directory.resolve("sync.log"));
        Instant started = Instant.parse("2026-01-01T00:00:00Z");
        Path first = directory.resolve("a");
        Path second = directory.resolve("b");
        Result updated = new Result(first, "main", Outcome.SYNCED, 0, null, List.of());
        Result failed = new Result(second, "dev", Outcome.FAILED, 2, "tab\tnew\nline\\slash", List.of());
        Report report = new Report(started, started.plusSeconds(5), 1, 0, 0, 1, 0, List.of(updated, failed));

        log.append(report);
        List<Report> loaded = log.read();

        assertEquals(1, loaded.size());
        Report restored = loaded.getFirst();
        assertEquals(started, restored.startedAt());
        assertEquals(started.plusSeconds(5), restored.finishedAt());
        assertEquals(1, restored.updated());
        assertEquals(0, restored.upToDate());
        assertEquals(0, restored.skipped());
        assertEquals(1, restored.failed());
        assertEquals(2, restored.results().size());
        assertEquals(first, restored.results().get(0).repository());
        assertEquals("tab\tnew\nline\\slash", restored.results().get(1).detail());
    }

    @Test
    void ignoresNotesAndReadsNewestFirst(@TempDir Path directory) throws Exception {
        GitSyncLog log = new GitSyncLog(directory.resolve("sync.log"));
        Instant older = Instant.parse("2026-01-01T00:00:00Z");
        Instant newer = Instant.parse("2026-01-01T01:00:00Z");
        log.append(new Report(older, older.plusSeconds(1), 1, 0, 0, 0, 0,
                List.of(new Result(directory, "main", Outcome.SYNCED, 0, null, List.of()))));
        log.note("a missed hour");
        log.append(new Report(newer, newer.plusSeconds(1), 0, 1, 0, 0, 0,
                List.of(new Result(directory, "main", Outcome.UP_TO_DATE, 0, null, List.of()))));

        List<Report> loaded = log.read();

        assertEquals(2, loaded.size());
        assertEquals(newer, loaded.get(0).startedAt());
        assertEquals(older, loaded.get(1).startedAt());
    }

    @Test
    void rotatesALegacyLogOnTheNextWrite(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("sync.log");
        Files.writeString(file, "2026-01-01T00:00:00Z sync 1 updated, 0 up to date, 0 skipped, 0 failed\n");
        GitSyncLog log = new GitSyncLog(file);

        log.note("migrating");

        assertTrue(Files.exists(directory.resolve("sync.log.old")));
        assertTrue(log.read().isEmpty());
        assertTrue(Files.readString(file).startsWith("V2"));
    }
}
