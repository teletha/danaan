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

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import laevatain.preference.Preferences;
import tuatha.de.danaan.sync.GitSyncService.Outcome;
import tuatha.de.danaan.sync.GitSyncService.Report;
import tuatha.de.danaan.sync.GitSyncService.Result;

/**
 * Reads and writes the structured Git synchronization history.
 * <p>
 * The file is a small, append-only table with one run header ({@code R}) and one result
 * ({@code D}) per repository. Tabs and newlines inside paths or error messages are escaped, so
 * a line stays a line. The format is intentionally private to this application; the Git management
 * activity is the reader.
 * </p>
 */
public final class GitSyncLog {

    private static final String VERSION = "V2";

    private static final long LIMIT = 1_000_000L;

    private static final int MAX_RUNS = 500;

    private static final Object LOCK = new Object();

    private static final GitSyncLog DEFAULT = new GitSyncLog(Preferences.directory().resolve("git-sync.log"));

    private final Path file;

    public GitSyncLog(Path file) {
        this.file = file.toAbsolutePath().normalize();
    }

    public static GitSyncLog get() {
        return DEFAULT;
    }

    public Path file() {
        return file;
    }

    /** Appends one completed run. Failures are logged and do not break the synchronizer. */
    public void append(Report report) {
        synchronized (LOCK) {
            try {
                ensureFormat();
                StringBuilder text = new StringBuilder();
                text.append('R').append('\t').append(report.startedAt()).append('\t').append(report.finishedAt())
                        .append('\t').append(report.updated()).append('\t').append(report.upToDate()).append('\t')
                        .append(report.skipped()).append('\t').append(report.failed()).append('\t')
                        .append(report.conflicts()).append(System.lineSeparator());
                for (Result result : report.results()) {
                    text.append('D').append('\t').append(result.outcome()).append('\t').append(result.behind()).append('\t')
                            .append(escape(result.branch())).append('\t').append(escape(result.detail())).append('\t')
                            .append(escape(result.repository() == null ? null : result.repository().toString()))
                            .append(System.lineSeparator());
                }
                Files.writeString(file, text, StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND);
            } catch (IOException error) {
                kiss.I.error("danaan", error);
            }
        }
    }

    /** Appends a note which is not part of a run, such as a missed hourly window. */
    public void note(String message) {
        synchronized (LOCK) {
            try {
                ensureFormat();
                String line = "M\t" + Instant.now() + "\t" + escape(message) + System.lineSeparator();
                Files.writeString(file, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException error) {
                kiss.I.error("danaan", error);
            }
        }
    }

    /** Reads the runs, newest first. A legacy log or an unreadable file yields an empty list. */
    public List<Report> read() throws IOException {
        synchronized (LOCK) {
            if (!Files.isRegularFile(file)) {
                return List.of();
            }
            List<Report> reports = new ArrayList<>();
            Builder current = null;
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (line.startsWith("R\t")) {
                    if (current != null) {
                        Report completed = current.build();
                        if (completed != null) {
                            reports.add(completed);
                        }
                    }
                    current = Builder.header(line);
                } else if (line.startsWith("D\t") && current != null) {
                    current.result(line);
                }
            }
            if (current != null) {
                Report completed = current.build();
                if (completed != null) {
                    reports.add(completed);
                }
            }
            reports.sort(Comparator.comparing(Report::startedAt).reversed());
            return reports.size() > MAX_RUNS ? List.copyOf(reports.subList(0, MAX_RUNS)) : reports;
        }
    }

    private void ensureFormat() throws IOException {
        Files.createDirectories(file.getParent());
        if (Files.exists(file)) {
            if (Files.size(file) > LIMIT || !hasCurrentVersion()) {
                Files.move(file, file.resolveSibling(file.getFileName() + ".old"), StandardCopyOption.REPLACE_EXISTING);
            }
        }
        if (!Files.exists(file) || Files.size(file) == 0) {
            Files.writeString(file, VERSION + System.lineSeparator(), StandardCharsets.UTF_8, StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        }
    }

    private boolean hasCurrentVersion() throws IOException {
        try (BufferedReader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            return VERSION.equals(reader.readLine());
        }
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        StringBuilder text = new StringBuilder(value.length() + 8);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
            case '\\' -> text.append("\\\\");
            case '\t' -> text.append("\\t");
            case '\n' -> text.append("\\n");
            case '\r' -> text.append("\\r");
            default -> text.append(c);
            }
        }
        return text.toString();
    }

    private static String unescape(String value) {
        StringBuilder text = new StringBuilder(value.length());
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c != '\\' || i + 1 == value.length()) {
                text.append(c);
                continue;
            }
            char next = value.charAt(++i);
            switch (next) {
            case 't' -> text.append('\t');
            case 'n' -> text.append('\n');
            case 'r' -> text.append('\r');
            case '\\' -> text.append('\\');
            default -> text.append(next);
            }
        }
        return text.toString();
    }

    private static final class Builder {
        private final Instant started;

        private final Instant finished;

        private final int updated;

        private final int upToDate;

        private final int skipped;

        private final int failed;

        private final List<Result> results = new ArrayList<>();

        private Builder(Instant started, Instant finished, int updated, int upToDate, int skipped, int failed) {
            this.started = started;
            this.finished = finished;
            this.updated = updated;
            this.upToDate = upToDate;
            this.skipped = skipped;
            this.failed = failed;
        }

        private static Builder header(String line) {
            String[] fields = line.split("\t", -1);
            if (fields.length < 7) {
                return null;
            }
            try {
                return new Builder(Instant.parse(fields[1]), Instant.parse(fields[2]), Integer.parseInt(fields[3]),
                        Integer.parseInt(fields[4]), Integer.parseInt(fields[5]), Integer.parseInt(fields[6]));
            } catch (RuntimeException error) {
                return null;
            }
        }

        private void result(String line) {
            String[] fields = line.split("\t", -1);
            if (fields.length < 6) {
                return;
            }
            Outcome outcome;
            try {
                outcome = Outcome.valueOf(fields[1]);
            } catch (RuntimeException error) {
                outcome = Outcome.FAILED;
            }
            int behind;
            try {
                behind = Integer.parseInt(fields[2]);
            } catch (NumberFormatException error) {
                behind = 0;
            }
            String branch = unescape(fields[3]);
            String detail = unescape(fields[4]);
            String repository = unescape(fields[5]);
            Path path;
            try {
                path = repository.isEmpty() ? null : Path.of(repository);
            } catch (RuntimeException error) {
                path = null;
            }
            results.add(new Result(path, branch, outcome, behind, detail.isEmpty() ? null : detail, List.of()));
        }

        private Report build() {
            int conflicts = 0;
            for (Result result : results) {
                if (result.outcome() == Outcome.CONFLICT) {
                    conflicts++;
                }
            }
            return new Report(started, finished, updated, upToDate, skipped, failed, conflicts, List.copyOf(results));
        }
    }
}
