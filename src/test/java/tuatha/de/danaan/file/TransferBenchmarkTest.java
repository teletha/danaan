/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.file.TransferEngine.Action;
import tuatha.de.danaan.file.TransferEngine.ProgressSink;
import tuatha.de.danaan.file.TransferEngine.Root;

/**
 * Measures the transfer engine against a plain sequential copy. This is a benchmark, not a
 * assertion of speed, so it stays out of a normal test run: pass {@code -Ddanaan.bench=true} to
 * enable it and {@code -Ddanaan.bench.target=<directory>} to aim it at a real share (for example
 * {@code N:\temp}). Without a target it measures against the local scratch directory, which shows
 * the engine's behaviour but not the network gain.
 */
class TransferBenchmarkTest {

    /** Files in the small-file corpus, sized to expose per-request overhead. */
    private static final int SMALL_FILES = 200;

    private static final int SMALL_SIZE = 64 * 1024;

    /** One large file exposes the read/write pipelining. */
    private static final int LARGE_SIZE = 64 * 1024 * 1024;

    @TempDir
    Path temporary;

    @Test
    void comparesEngineWithSequentialCopy() throws Exception {
        assumeTrue(Boolean.getBoolean("danaan.bench"), "enable with -Ddanaan.bench=true");
        Path base = Path.of(System.getProperty("danaan.bench.target", temporary.resolve("bench").toString()));
        Files.createDirectories(base);

        Path small = Files.createDirectories(temporary.resolve("small"));
        byte[] payload = new byte[SMALL_SIZE];
        for (int index = 0; index < SMALL_FILES; index++) {
            Files.write(small.resolve("file-" + index + ".bin"), payload);
        }
        Path large = temporary.resolve("large.bin");
        Files.write(large, new byte[LARGE_SIZE]);

        report("target = " + base + " (" + (WindowsNative.isRemote(base) ? "remote" : "local") + ")");
        long corpus = (long) SMALL_FILES * SMALL_SIZE + LARGE_SIZE;
        List<Path> rounds = new ArrayList<>();
        try {
            for (int round = 0; round < 2; round++) {
                Path sequential = Files.createDirectories(base.resolve("round-" + round + "-sequential"));
                Path engine = Files.createDirectories(base.resolve("round-" + round + "-engine"));
                rounds.add(sequential);
                rounds.add(engine);
                long baseline = time(() -> copySequentially(small, large, sequential));
                long parallel = time(() -> runEngine(small, large, engine));
                report(String.format("round %d: sequential %,d ms (%.1f MB/s) · engine %,d ms (%.1f MB/s)", round,
                        baseline, rate(corpus, baseline), parallel, rate(corpus, parallel)));
                assertEquals(SMALL_FILES + 1, count(engine));
            }
        } finally {
            rounds.forEach(TransferBenchmarkTest::deleteQuietly);
        }
    }

    private static void report(String line) throws IOException {
        System.err.println(line);
        String file = System.getProperty("danaan.bench.report", "");
        if (!file.isBlank()) {
            Files.writeString(Path.of(file), line + System.lineSeparator(), StandardOpenOption.CREATE,
                    StandardOpenOption.APPEND);
        }
    }

    private static double rate(long bytes, long millis) {
        return millis <= 0 ? 0 : bytes / 1024d / 1024d * 1000 / millis;
    }

    private static void deleteQuietly(Path directory) {
        try (Stream<Path> paths = Files.walk(directory)) {
            paths.sorted(Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (IOException ignored) {
                    // A leftover scratch folder is not worth failing the benchmark for.
                }
            });
        } catch (IOException ignored) {
        }
    }

    /**
     * Moves the corpus to the target and counts how often progress was reported. A silent move means
     * the engine fell back to a single bulk operation instead of streaming the bytes.
     */
    @Test
    void reportsProgressWhileMovingToTheTarget() throws Exception {
        assumeTrue(Boolean.getBoolean("danaan.bench"), "enable with -Ddanaan.bench=true");
        Path base = Path.of(System.getProperty("danaan.bench.target", temporary.resolve("bench").toString()));
        Files.createDirectories(base);

        Path payload = Files.createDirectories(temporary.resolve("move-source"));
        Path file = payload.resolve("bulk.bin");
        Files.write(file, new byte[LARGE_SIZE]);
        Path destination = Files.createDirectories(
                base.resolve("move-" + Long.toHexString(System.nanoTime())));
        try {
            AtomicInteger reports = new AtomicInteger();
            AtomicLong bytes = new AtomicLong();
            long elapsed = time(() -> TransferEngine.run(List.of(new Root(file, destination.resolve("bulk.bin"))),
                    Action.MOVE, false, false, new ProgressSink() {
                        @Override
                        public void planned(long totalBytes, int totalFiles) {
                        }

                        @Override
                        public void transferred(long count) {
                            reports.incrementAndGet();
                            bytes.addAndGet(count);
                        }

                        @Override
                        public void itemStarted(String item) {
                        }

                        @Override
                        public void fileDone(String item) {
                        }
                    }, () -> {
            }));
            report(String.format("move: %,d ms (%.1f MB/s) · %d progress reports · moved=%s source=%s", elapsed,
                    rate(LARGE_SIZE, elapsed), reports.get(), Files.exists(destination.resolve("bulk.bin")),
                    Files.exists(file)));
            assertTrue(reports.get() > 10, "the bar must keep moving during a cross-store move");
            assertFalse(Files.exists(file), "the source is gone after a move");
        } finally {
            deleteQuietly(destination);
        }
    }

    private void runEngine(Path small, Path large, Path destination) throws IOException {
        List<Root> roots = new ArrayList<>();
        try (Stream<Path> files = Files.list(small)) {
            files.forEach(file -> roots.add(new Root(file, destination.resolve(file.getFileName()))));
        }
        roots.add(new Root(large, destination.resolve(large.getFileName())));
        TransferEngine.run(roots, Action.COPY, false, false, new ProgressSink() {
            @Override
            public void planned(long totalBytes, int totalFiles) {
            }

            @Override
            public void transferred(long bytes) {
            }

            @Override
            public void itemStarted(String item) {
            }

            @Override
            public void fileDone(String item) {
            }
        }, () -> {
        });
    }

    /** The naive loop the engine replaced: one file after another, read then write. */
    private void copySequentially(Path small, Path large, Path destination) throws IOException {
        ByteBuffer buffer = ByteBuffer.allocate(1024 * 1024);
        try (Stream<Path> files = Files.list(small)) {
            for (Path file : files.toList()) {
                copyOne(file, destination.resolve(file.getFileName()), buffer);
            }
        }
        copyOne(large, destination.resolve(large.getFileName()), buffer);
    }

    private void copyOne(Path source, Path target, ByteBuffer buffer) throws IOException {
        try (FileChannel input = FileChannel.open(source, StandardOpenOption.READ);
                FileChannel output = FileChannel.open(target, StandardOpenOption.WRITE, StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING)) {
            while (input.read(buffer) >= 0) {
                buffer.flip();
                while (buffer.hasRemaining()) {
                    output.write(buffer);
                }
                buffer.clear();
            }
        }
    }

    private long time(ThrowingRunnable action) throws Exception {
        AtomicLong elapsed = new AtomicLong();
        long started = System.nanoTime();
        action.run();
        elapsed.set((System.nanoTime() - started) / 1_000_000);
        return elapsed.get();
    }

    private int count(Path destination) throws IOException {
        try (Stream<Path> files = Files.list(destination)) {
            return (int) files.count();
        }
    }

    @FunctionalInterface
    private interface ThrowingRunnable {
        void run() throws Exception;
    }
}
