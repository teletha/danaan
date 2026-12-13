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

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedByInterruptException;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.FileStore;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The copy/move engine of the file manager, built the way the fast copy tools are.
 * <p>
 * Two effects dominate a transfer, especially over SMB: too few requests in flight, where the round
 * trip rather than the bandwidth sets the rate, and one file waiting for its own writes. So the
 * engine runs many file jobs at once, pipelines the reads and writes of each large file through a
 * ring of buffers, and nudges the concurrency up or down from the throughput it actually observes.
 * A tree that a single rename can carry is never split into jobs at all.
 * </p>
 */
final class TransferEngine {

    /** Receives progress from the workers; implemented by the task layer, or ignored entirely. */
    interface ProgressSink {
        ProgressSink NONE = new ProgressSink() {
            @Override
            public void scanning(int filesFound) {
            }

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
        };

        /** Reports more discovered source files while the tree is still being measured. */
        default void scanning(int filesFound) {
        }

        /** Publishes the totals once the sources are measured, before any byte moves. */
        void planned(long totalBytes, int totalFiles);

        void transferred(long bytes);

        void itemStarted(String item);

        void fileDone(String item);
    }

    /** Whether the originals stay in place. */
    enum Action {
        COPY, MOVE
    }

    /** One source and the single path it becomes at the destination. */
    record Root(Path source, Path destination) {
    }

    /** One file to transfer, with the destination parent already decided. */
    private record Work(Path source, Path target, long size, boolean link, boolean rename) {
    }

    /** A measured tree: directories to recreate, files to transfer, and the byte total. */
    private record Plan(List<Path> directories, List<Work> files, long bytes) {
    }

    /** Marks the end of a pipelined file's chunks. */
    private static final Object END = new Object();

    private static final long PIPELINE_THRESHOLD = 4L * 1024 * 1024;

    private static final int BUFFER_SIZE = 1024 * 1024;

    /** Buffers one pipelined file holds, so a read and a write are always in flight together. */
    private static final int PIPELINE_DEPTH = 4;

    /** How often the tuner compares throughput before adding or dropping workers. */
    private static final long TUNING_INTERVAL_MS = 1200;

    private static final int REMOTE_START = 8;

    private static final int REMOTE_MIN = 2;

    private static final int REMOTE_MAX = 16;

    private static final int LOCAL_START = 4;

    private static final int LOCAL_MIN = 1;

    private static final int LOCAL_MAX = 8;

    private final List<Root> roots;

    private final Action action;

    private final boolean replace;

    private final boolean skipExisting;

    private final ProgressSink sink;

    private final Runnable cancellationCheck;

    private final AtomicBoolean stopped = new AtomicBoolean();

    private final AtomicReference<Throwable> failure = new AtomicReference<>();

    private final AtomicLong counted = new AtomicLong();

    /** Cleared once a same-store rename turns out to be refused, so later files skip the attempt. */
    private volatile boolean renameable = true;

    private final boolean remote;

    private TransferEngine(List<Root> roots, Action action, boolean replace, boolean skipExisting,
            ProgressSink sink, Runnable cancellationCheck) {
        this.roots = List.copyOf(roots);
        this.action = action;
        this.replace = replace;
        this.skipExisting = skipExisting;
        this.cancellationCheck = cancellationCheck;
        this.remote = this.roots.stream()
                .anyMatch(root -> WindowsNative.isRemote(root.source()) || WindowsNative.isRemote(root.destination()));
        // Byte counts are summed here so the tuner can watch throughput without asking the UI sink.
        this.sink = new ProgressSink() {
            @Override
            public void planned(long totalBytes, int totalFiles) {
                sink.planned(totalBytes, totalFiles);
            }

            @Override
            public void transferred(long bytes) {
                counted.addAndGet(bytes);
                sink.transferred(bytes);
            }

            @Override
            public void itemStarted(String item) {
                sink.itemStarted(item);
            }

            @Override
            public void fileDone(String item) {
                sink.fileDone(item);
            }
        };
    }

    /** Transfers every root to its destination, blocking until finished. */
    static void run(List<Root> roots, Action action, boolean replace, boolean skipExisting, ProgressSink sink,
            Runnable cancellationCheck) throws IOException {
        new TransferEngine(roots, action, replace, skipExisting, sink, cancellationCheck).execute();
    }

    private void execute() throws IOException {
        Plan plan = measure();
        Set<Work> renamed = action == Action.MOVE ? renameWholeTrees(plan.files()) : Set.of();
        List<Work> files = plan.files().stream().filter(work -> !renamed.contains(work)).toList();

        sink.planned(plan.bytes(), plan.files().size());
        if (!renamed.isEmpty()) {
            sink.transferred(renamed.stream().mapToLong(Work::size).sum());
            for (Work work : renamed) {
                sink.fileDone(name(work.source()));
            }
        }
        if (files.isEmpty()) {
            rethrow();
            return;
        }

        int start = Math.min(startParallelism(), files.size());
        Gate gate = new Gate(start, remote ? REMOTE_MIN : LOCAL_MIN, remote ? REMOTE_MAX : LOCAL_MAX);
        ExecutorService workers = Executors.newFixedThreadPool(Math.max(start, remote ? REMOTE_MAX : LOCAL_MAX),
                runnable -> {
                    Thread thread = new Thread(runnable, "danaan-transfer");
                    thread.setDaemon(true);
                    return thread;
                });
        try {
            createDirectories(workers, gate, plan.directories());
            Thread tuner = tune(gate, files.size());
            transfer(workers, gate, files);
            if (tuner != null) {
                tuner.interrupt();
            }
        } finally {
            stopped.set(true);
            gate.wake();
            workers.shutdownNow();
        }
        rethrow();
        if (action == Action.MOVE) {
            removeSourceTrees();
        }
    }

    /** Measures every source once, walking each root in its own thread. */
    private Plan measure() throws IOException {
        List<Work> files = new ArrayList<>();
        List<Path> directories = new ArrayList<>();
        AtomicLong bytes = new AtomicLong();
        AtomicReference<Throwable> error = new AtomicReference<>();
        List<Thread> walkers = new ArrayList<>();
        for (Root root : roots) {
            Thread walker = new Thread(() -> {
                try {
                    Plan measured = measure(root);
                    synchronized (files) {
                        directories.addAll(measured.directories());
                        files.addAll(measured.files());
                        bytes.addAndGet(measured.bytes());
                    }
                } catch (Throwable e) {
                    error.compareAndSet(null, e);
                }
            }, "danaan-transfer-scan");
            walker.setDaemon(true);
            walkers.add(walker);
            walker.start();
        }
        for (Thread walker : walkers) {
            try {
                walker.join();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new CancellationException();
            }
        }
        Throwable failure = error.get();
        if (failure != null) {
            rethrow(failure);
        }
        files.sort(Comparator.comparing(Work::source));
        return new Plan(directories.stream().distinct().toList(), List.copyOf(files), bytes.get());
    }

    private Plan measure(Root root) throws IOException {
        Path source = root.source();
        Path destination = root.destination();
        boolean rename = action == Action.MOVE && renameable && sameStore(source, destination);
        List<Path> directories = new ArrayList<>();
        List<Work> files = new ArrayList<>();
        long[] bytes = new long[1];
        if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
            directories.add(destination);
            Files.walkFileTree(source, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                    directories.add(destination.resolve(source.relativize(directory)));
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    files.add(new Work(file, destination.resolve(source.relativize(file)), attributes.size(),
                            attributes.isSymbolicLink(), rename));
                    bytes[0] += attributes.size();
                    if (files.size() % 512 == 0) {
                        sink.scanning(files.size());
                    }
                    return FileVisitResult.CONTINUE;
                }
            });
        } else {
            BasicFileAttributes attributes = Files.readAttributes(source, BasicFileAttributes.class,
                    LinkOption.NOFOLLOW_LINKS);
            files.add(new Work(source, destination, attributes.size(), attributes.isSymbolicLink(), rename));
            bytes[0] = attributes.size();
            if (destination.getParent() != null) {
                directories.add(destination.getParent());
            }
        }
        return new Plan(directories, files, bytes[0]);
    }

    /**
     * Moves whole trees with one rename where the store allows it, which is what makes a local
     * "move to another folder" instant. Everything else keeps the per-file path.
     */
    private Set<Work> renameWholeTrees(List<Work> files) {
        Set<Work> done = new HashSet<>();
        for (Root root : roots) {
            if (!Files.isDirectory(root.source(), LinkOption.NOFOLLOW_LINKS) || Files.exists(root.destination())) {
                continue;
            }
            if (!sameStore(root.source(), root.destination().getParent())) {
                continue;
            }
            List<Work> contained = files.stream().filter(work -> work.source().startsWith(root.source())).toList();
            if (contained.isEmpty()) {
                continue;
            }
            try {
                Files.move(root.source(), root.destination(), StandardCopyOption.ATOMIC_MOVE);
                done.addAll(contained);
            } catch (IOException | RuntimeException ignored) {
                // Open files, permissions or a cross-link refusal: the per-file path handles it.
            }
        }
        return done;
    }

    private void createDirectories(ExecutorService workers, Gate gate, List<Path> directories) throws IOException {
        List<Path> ordered = directories.stream().sorted(Comparator.comparingInt(Path::getNameCount)).toList();
        if (ordered.isEmpty()) {
            return;
        }
        CountDownLatch settled = new CountDownLatch(ordered.size());
        for (Path directory : ordered) {
            workers.execute(() -> {
                try {
                    gate.acquire();
                    try {
                        if (!stopped.get()) {
                            Files.createDirectories(directory);
                        }
                    } finally {
                        gate.release();
                    }
                } catch (Throwable e) {
                    record(e);
                } finally {
                    settled.countDown();
                }
            });
        }
        await(settled);
        rethrow();
    }

    private void transfer(ExecutorService workers, Gate gate, List<Work> files) {
        CountDownLatch settled = new CountDownLatch(files.size());
        for (Work work : files) {
            workers.execute(() -> {
                try {
                    gate.acquire();
                    try {
                        if (!stopped.get()) {
                            transfer(work);
                        }
                    } finally {
                        gate.release();
                    }
                } catch (Throwable e) {
                    record(e);
                } finally {
                    settled.countDown();
                }
            });
        }
        await(settled);
    }

    private void transfer(Work work) throws IOException {
        if (stopped.get()) {
            return;
        }
        cancellationCheck.run();
        sink.itemStarted(name(work.source()));
        long reported;
        try {
            reported = work.link() ? copyLink(work)
                    : action == Action.MOVE ? move(work)
                    : work.size() >= PIPELINE_THRESHOLD ? copy(work) : copySequentially(work);
        } catch (FileAlreadyExistsException exists) {
            if (!skipExisting) {
                throw exists;
            }
            // A skipped file still counts against the total, or the bar never reaches 100%.
            reported = -1;
        }
        if (work.size() > reported) {
            sink.transferred(work.size() - Math.max(0, reported));
        }
        sink.fileDone(name(work.source()));
    }

    /** Copies a symbolic link itself rather than what it points at. */
    private long copyLink(Work work) throws IOException {
        Files.copy(work.source(), work.target(), StandardCopyOption.COPY_ATTRIBUTES,
                StandardCopyOption.REPLACE_EXISTING);
        return 0;
    }

    /**
     * Moves one file. A same-store rename is instant and reports no bytes; anything else goes
     * through the copy path so the bar keeps moving. {@code Files.move} is deliberately not used as
     * a fallback across stores, because it copies silently and the progress would freeze.
     */
    private long move(Work work) throws IOException {
        if (work.rename() && renameable) {
            try {
                if (replace) {
                    Files.move(work.source(), work.target(), StandardCopyOption.ATOMIC_MOVE,
                            StandardCopyOption.REPLACE_EXISTING);
                } else {
                    Files.move(work.source(), work.target(), StandardCopyOption.ATOMIC_MOVE);
                }
                return 0;
            } catch (AtomicMoveNotSupportedException crossStore) {
                renameable = false;
            }
        }
        long copied = work.size() >= PIPELINE_THRESHOLD ? copy(work) : copySequentially(work);
        Files.delete(work.source());
        return copied;
    }

    /**
     * Whether a file can be moved with one rename, i.e. source and destination share a store. The
     * destination rarely exists yet, so the closest existing ancestor decides.
     */
    private boolean sameStore(Path source, Path destination) {
        try {
            FileStore from = Files.getFileStore(source);
            Path existing = destination;
            while (existing != null && !Files.exists(existing)) {
                existing = existing.getParent();
            }
            return existing == null || from.equals(Files.getFileStore(existing));
        } catch (IOException e) {
            return false;
        }
    }

    /** Copies a small file with the worker's own thread; a pipeline would cost more than it saves. */
    private long copySequentially(Work work) throws IOException {
        long total = 0;
        ByteBuffer buffer = ByteBuffer.allocateDirect(BUFFER_SIZE);
        try (FileChannel input = FileChannel.open(work.source(), StandardOpenOption.READ);
                FileChannel output = openOutput(work.target())) {
            long size = input.size();
            long position = 0;
            while (position < size) {
                if (stopped.get()) {
                    throw new CancellationException();
                }
                buffer.clear();
                buffer.limit((int) Math.min(BUFFER_SIZE, size - position));
                int read = input.read(buffer, position);
                if (read < 0) {
                    break;
                }
                buffer.flip();
                while (buffer.hasRemaining()) {
                    output.write(buffer);
                }
                position += read;
                total += read;
                sink.transferred(read);
            }
        } catch (ClosedByInterruptException interrupted) {
            throw new CancellationException();
        }
        syncTime(work.source(), work.target());
        return total;
    }

    /**
     * Copies a large file with a reader filling buffers while this thread drains them, so the write
     * round trip of one chunk overlaps the read round trip of the next.
     */
    private long copy(Work work) throws IOException {
        ArrayBlockingQueue<ByteBuffer> free = new ArrayBlockingQueue<>(PIPELINE_DEPTH);
        for (int index = 0; index < PIPELINE_DEPTH; index++) {
            free.add(ByteBuffer.allocateDirect(BUFFER_SIZE));
        }
        ArrayBlockingQueue<Object> ready = new ArrayBlockingQueue<>(PIPELINE_DEPTH);
        Thread reader = new Thread(() -> fill(work.source(), free, ready), "danaan-transfer-read");
        reader.setDaemon(true);
        reader.start();
        long written = 0;
        try (FileChannel output = openOutput(work.target())) {
            while (true) {
                Object slot = poll(ready, reader);
                if (slot == END) {
                    break;
                }
                if (slot instanceof Throwable error) {
                    rethrow(error);
                }
                ByteBuffer buffer = (ByteBuffer) slot;
                int chunk = buffer.remaining();
                while (buffer.hasRemaining()) {
                    output.write(buffer);
                }
                written += chunk;
                buffer.clear();
                free.add(buffer);
                if (stopped.get()) {
                    throw new CancellationException();
                }
            }
        } finally {
            // The reader may still be blocked on a full queue; wake it either way.
            reader.interrupt();
        }
        syncTime(work.source(), work.target());
        return written;
    }

    private Object poll(ArrayBlockingQueue<Object> ready, Thread reader) throws IOException {
        while (true) {
            try {
                Object slot = ready.poll(200, TimeUnit.MILLISECONDS);
                if (slot != null) {
                    return slot;
                }
                if (stopped.get()) {
                    throw new CancellationException();
                }
                if (!reader.isAlive()) {
                    return END;
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new CancellationException();
            }
        }
    }

    /** Streams the source into {@code ready}, reporting bytes as they arrive. */
    private void fill(Path source, ArrayBlockingQueue<ByteBuffer> free, ArrayBlockingQueue<Object> ready) {
        try (FileChannel input = FileChannel.open(source, StandardOpenOption.READ)) {
            long size = input.size();
            long position = 0;
            while (position < size) {
                ByteBuffer buffer = free.poll(200, TimeUnit.MILLISECONDS);
                if (buffer == null) {
                    if (stopped.get()) {
                        return;
                    }
                    continue;
                }
                buffer.clear();
                int read = input.read(buffer, position);
                if (read < 0) {
                    break;
                }
                position += read;
                // Hand the writer a buffer whose remaining bytes are exactly what was read.
                buffer.flip();
                sink.transferred(read);
                ready.put(buffer);
            }
            ready.put(END);
        } catch (Throwable e) {
            try {
                ready.put(e);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private FileChannel openOutput(Path target) throws IOException {
        return replace
                ? FileChannel.open(target, StandardOpenOption.WRITE, StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING)
                : FileChannel.open(target, StandardOpenOption.WRITE, StandardOpenOption.CREATE_NEW);
    }

    /** Deletes the source directories a move emptied, deepest first, leaving skipped content alone. */
    private void removeSourceTrees() {
        for (Root root : roots) {
            if (!Files.isDirectory(root.source(), LinkOption.NOFOLLOW_LINKS)) {
                continue;
            }
            List<Path> directories = new ArrayList<>();
            try (var stream = Files.walk(root.source())) {
                stream.filter(directory -> Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS))
                        .forEach(directories::add);
            } catch (IOException ignored) {
                // Walk what is still readable.
            }
            directories.stream().sorted(Comparator.comparingInt((Path path) -> path.getNameCount()).reversed())
                    .forEach(TransferEngine::deleteQuietly);
        }
    }

    private static void deleteQuietly(Path directory) {
        try {
            Files.delete(directory);
        } catch (IOException ignored) {
            // Skipped files keep their folder alive, which is the honest outcome.
        }
    }

    /** Raises or lowers the in-flight job count from the measured throughput. */
    private Thread tune(Gate gate, int jobs) {
        if (jobs < 4 || (remote ? REMOTE_MAX : LOCAL_MAX) <= (remote ? REMOTE_MIN : LOCAL_MIN)) {
            return null;
        }
        Thread tuner = new Thread(() -> {
            long previousBytes = 0;
            long previousNanos = System.nanoTime();
            while (!stopped.get() && !Thread.currentThread().isInterrupted()) {
                try {
                    Thread.sleep(TUNING_INTERVAL_MS);
                } catch (InterruptedException interrupted) {
                    return;
                }
                long now = System.nanoTime();
                long bytes = counted.get();
                double seconds = (now - previousNanos) / 1e9;
                double rate = seconds > 0 ? (bytes - previousBytes) / seconds : 0;
                previousBytes = bytes;
                previousNanos = now;
                gate.tune(rate);
            }
        }, "danaan-transfer-tuner");
        tuner.setDaemon(true);
        tuner.start();
        return tuner;
    }

    private int startParallelism() {
        return remote ? REMOTE_START : LOCAL_START;
    }

    private void await(CountDownLatch latch) {
        while (true) {
            try {
                if (latch.await(300, TimeUnit.MILLISECONDS) || stopped.get()) {
                    return;
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                record(new CancellationException());
                return;
            }
        }
    }

    private void record(Throwable error) {
        stopped.set(true);
        failure.compareAndSet(null, error);
    }

    private void rethrow() throws IOException {
        Throwable error = failure.get();
        if (error != null) {
            rethrow(error);
        }
    }

    private static void rethrow(Throwable error) throws IOException {
        if (error instanceof CancellationException cancelled) {
            throw cancelled;
        }
        if (error instanceof IOException io) {
            throw io;
        }
        if (error instanceof RuntimeException runtime) {
            throw runtime;
        }
        throw new IOException(String.valueOf(error.getMessage()), error);
    }

    private static String name(Path path) {
        Path name = path.getFileName();
        return name == null ? path.toString() : name.toString();
    }

    /** Applies the source modification time so a copy keeps the original's capture date. */
    private static void syncTime(Path source, Path target) {
        try {
            Files.setLastModifiedTime(target, Files.getLastModifiedTime(source));
        } catch (IOException ignored) {
            // Some providers refuse the timestamp; the bytes are what matter.
        }
    }

    /** A semaphore whose permit count follows the tuner while jobs stay queued. */
    private static final class Gate extends Semaphore {

        private final int minimum;

        private final int maximum;

        private final AtomicLong lastRate = new AtomicLong(-1);

        private final AtomicInteger limit;

        Gate(int start, int minimum, int maximum) {
            super(start);
            this.minimum = minimum;
            this.maximum = maximum;
            this.limit = new AtomicInteger(Math.clamp(start, minimum, maximum));
        }

        /** Widens while extra workers still add throughput, narrows when they do not. */
        void tune(double rate) {
            long previous = lastRate.getAndSet((long) rate);
            if (previous <= 0 || rate <= 0) {
                return;
            }
            int current = limit.get();
            if (rate > previous * 1.08) {
                if (current + 2 <= maximum && limit.compareAndSet(current, current + 2)) {
                    release(2);
                }
            } else if (rate < previous * 0.9) {
                if (current - 2 >= minimum && limit.compareAndSet(current, current - 2)) {
                    reducePermits(2);
                }
            }
        }

        /** Frees anyone waiting for a permit so the pool can shut down. */
        void wake() {
            release(maximum + 4);
        }
    }
}
