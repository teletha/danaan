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

import java.awt.Desktop;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.ClosedByInterruptException;
import java.nio.channels.FileChannel;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.FileVisitResult;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import laevatain.task.Task;
import laevatain.task.TaskContext;
import psychopath.Folder;
import psychopath.Locator;
import psychopath.Option;
import psychopath.Progress;
import tuatha.de.danaan.util.PathUtil;
import tuatha.de.danaan.util.SizeFormat;

/** File operations for the file manager: chunked copy/move with byte progress, plus psychopath delete/pack. */
public final class FileOperations {

    private static final Set<String> WINDOWS_EXECUTABLES = Set.of("exe", "com");

    /** Chunk cap for byte-progress copies, so one huge file still reports as it goes. */
    private static final long TRANSFER_CHUNK = 1024L * 1024;

    public interface Listener {
        void progress(Progress progress);

        void done(Exception error);
    }

    public enum DeleteAction {
        STOP, SKIP, RETRY
    }

    public record DeleteDecision(DeleteAction action, boolean applyToRemaining) {
    }

    @FunctionalInterface
    public interface DeleteFailureHandler {
        DeleteDecision resolve(Path path, IOException error) throws IOException;
    }

    private final ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "danaan-file-operations");
        thread.setDaemon(true);
        return thread;
    });

    public void copy(List<Path> sources, Path target, boolean replace, Listener listener) {
        List<Path> requested = List.copyOf(sources);
        List<Path> directories = new ArrayList<>();
        run(listener, () -> {
            try {
                captureDirectories(requested, target, directories);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return sources(requested).trackCopyingTo(Locator.directory(target), conflict(replace));
        }, () -> {
            try {
                restoreDirectories(directories, replace);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    /** Copies each source to its explicit destination, used when a copy needs a new name. */
    public void copyAs(List<Path> sources, List<Path> destinations, boolean replace, Listener listener) {
        List<Path> requestedSources = List.copyOf(sources);
        List<Path> requestedDestinations = List.copyOf(destinations);
        if (requestedSources.size() != requestedDestinations.size()) {
            throw new IllegalArgumentException("sources and destinations must have the same size");
        }
        worker.execute(() -> {
            SwingUtilities.invokeLater(() -> listener.progress(null));
            Exception failure = null;
            try {
                for (int index = 0; index < requestedSources.size(); index++) {
                    copyTree(requestedSources.get(index), requestedDestinations.get(index), replace, false,
                            ProgressSink.NONE);
                }
            } catch (Exception e) {
                failure = e;
            }
            Exception error = failure;
            SwingUtilities.invokeLater(() -> listener.done(error));
        });
    }

    public void move(List<Path> sources, Path target, boolean replace, Listener listener) {
        List<Path> requested = List.copyOf(sources);
        List<Path> directories = new ArrayList<>();
        run(listener, () -> {
            try {
                captureDirectories(requested, target, directories);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
            return sources(requested).trackMovingTo(Locator.directory(target), conflict(replace));
        }, () -> {
            try {
                restoreDirectories(directories, replace);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        });
    }

    public void delete(List<Path> sources, Listener listener) {
        run(listener, () -> sources(sources).trackDeleting(option -> option));
    }

    public void rename(List<FileRename.Change> changes, Listener listener) {
        List<FileRename.Change> requested = List.copyOf(changes);
        worker.execute(() -> {
            SwingUtilities.invokeLater(() -> listener.progress(null));
            Exception error = null;
            try {
                FileRename.apply(requested);
            } catch (Exception e) {
                error = e;
            }
            Exception failure = error;
            SwingUtilities.invokeLater(() -> listener.done(failure));
        });
    }

    /** Creates one directory on the operation thread so a slow network share cannot freeze the UI. */
    public void createDirectory(Path directory, Consumer<Exception> completed) {
        worker.execute(() -> {
            Exception failure = null;
            try {
                Files.createDirectory(directory);
            } catch (Exception e) {
                failure = e;
            }
            Exception error = failure;
            SwingUtilities.invokeLater(() -> completed.accept(error));
        });
    }

    /** Creates nested directory trees, reporting the first failure after attempting every path. */
    public void createDirectories(List<Path> directories, Consumer<Exception> completed) {
        List<Path> requested = List.copyOf(directories);
        worker.execute(() -> {
            Exception failure = null;
            for (Path directory : requested) {
                try {
                    Files.createDirectories(directory);
                } catch (Exception e) {
                    if (failure == null) {
                        failure = e;
                    } else {
                        failure.addSuppressed(e);
                    }
                }
            }
            Exception error = failure;
            SwingUtilities.invokeLater(() -> completed.accept(error));
        });
    }

    /** Creates empty files, including any missing parent directories. */
    public void createFiles(List<Path> files, Consumer<Exception> completed) {
        List<Path> requested = List.copyOf(files);
        worker.execute(() -> {
            Exception failure = null;
            for (Path file : requested) {
                try {
                    Files.createDirectories(file.getParent());
                    Files.createFile(file);
                } catch (Exception e) {
                    if (failure == null) {
                        failure = e;
                    } else {
                        failure.addSuppressed(e);
                    }
                }
            }
            Exception error = failure;
            SwingUtilities.invokeLater(() -> completed.accept(error));
        });
    }

    /** Writes the selected paths into a ZIP archive. */
    public void pack(List<Path> sources, Path archive, Listener listener) {
        run(listener, () -> {
            try {
                Files.deleteIfExists(archive);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            return sources(sources).trackPackingTo(Locator.file(archive), option -> option);
        });
    }

    /** Extracts an archive into a directory. */
    public void extract(Path archive, Path target, Listener listener) {
        run(listener, () -> Locator.file(archive).trackUnpackingTo(Locator.directory(target), option -> option));
    }

    /** Creates a cancellable copy task; submit it to a {@link laevatain.task.VirtualThreadPool}. */
    public Task<Void> copyTask(List<Path> sources, Path target, boolean replace) {
        List<Path> requested = List.copyOf(sources);
        List<Path> directories = new ArrayList<>();
        return Task.of("ファイルをコピー", context -> {
            TaskProgressSink sink = new TaskProgressSink(context, requested);
            captureDirectories(requested, target, directories);
            for (Path source : requested) {
                context.checkCancelled();
                copyTree(source, childOf(target, source), replace, !replace, sink);
            }
            sink.finish();
            restoreDirectories(directories, replace);
            return null;
        });
    }

    /** Creates a cancellable task which copies sources to their explicit destinations. */
    public Task<Void> copyAsTask(List<Path> sources, List<Path> destinations, boolean replace) {
        List<Path> requestedSources = List.copyOf(sources);
        List<Path> requestedDestinations = List.copyOf(destinations);
        if (requestedSources.size() != requestedDestinations.size()) {
            throw new IllegalArgumentException("sources and destinations must have the same size");
        }
        return Task.of("ファイルをコピー", context -> {
            TaskProgressSink sink = new TaskProgressSink(context, requestedSources);
            for (int index = 0; index < requestedSources.size(); index++) {
                context.checkCancelled();
                copyTree(requestedSources.get(index), requestedDestinations.get(index), replace, false, sink);
            }
            sink.finish();
            return null;
        });
    }

    /** Creates a cancellable task which moves sources to their explicit destinations. */
    public Task<Void> moveAsTask(List<Path> sources, List<Path> destinations, boolean replace) {
        List<Path> requestedSources = List.copyOf(sources);
        List<Path> requestedDestinations = List.copyOf(destinations);
        if (requestedSources.size() != requestedDestinations.size()) {
            throw new IllegalArgumentException("sources and destinations must have the same size");
        }
        return Task.of("ファイルを移動", context -> {
            TaskProgressSink sink = new TaskProgressSink(context, requestedSources);
            for (int index = 0; index < requestedSources.size(); index++) {
                context.checkCancelled();
                moveTree(requestedSources.get(index), requestedDestinations.get(index), replace, false, sink);
            }
            sink.finish();
            return null;
        });
    }

    /** Creates a cancellable move task. */
    public Task<Void> moveTask(List<Path> sources, Path target, boolean replace) {
        List<Path> requested = List.copyOf(sources);
        List<Path> directories = new ArrayList<>();
        return Task.of("ファイルを移動", context -> {
            TaskProgressSink sink = new TaskProgressSink(context, requested);
            captureDirectories(requested, target, directories);
            for (Path source : requested) {
                context.checkCancelled();
                moveTree(source, childOf(target, source), replace, !replace, sink);
            }
            sink.finish();
            restoreDirectories(directories, replace);
            return null;
        });
    }

    /** Creates a cancellable delete task. */
    public Task<Void> deleteTask(List<Path> sources) {
        return deleteTask(sources, (path, error) -> {
            throw error;
        });
    }

    /** Creates a delete task which lets its caller decide how to handle individual failures. */
    public Task<Void> deleteTask(List<Path> sources, DeleteFailureHandler failures) {
        List<Path> requested = List.copyOf(sources);
        return Task.of("ファイルを削除", context -> {
            new FileDeletion(context, failures).delete(requested);
            return null;
        });
    }

    /** Creates a cancellable rename task. */
    public Task<Void> renameTask(List<FileRename.Change> changes) {
        List<FileRename.Change> requested = List.copyOf(changes);
        return Task.of("名前を変更", context -> {
            context.checkCancelled();
            FileRename.apply(requested);
            context.progress(requested.size(), Math.max(1, requested.size()), "名前を変更しました");
            return null;
        });
    }

    /** Creates a cancellable task which writes the selected paths into a ZIP archive. */
    public Task<Void> packTask(List<Path> sources, Path archive) {
        List<Path> requested = List.copyOf(sources);
        return Task.of("アーカイブを作成", context -> {
            try {
                Files.deleteIfExists(archive);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            runTask(context, () -> sources(requested).trackPackingTo(Locator.file(archive), option -> option), () -> {
            });
            return null;
        });
    }

    /** Creates a cancellable task which extracts an archive into a directory. */
    public Task<Void> extractTask(Path archive, Path target) {
        return Task.of("アーカイブを展開", context -> {
            runTask(context, () -> Locator.file(archive).trackUnpackingTo(Locator.directory(target), option -> option),
                    () -> {
                    });
            return null;
        });
    }

    /** Opens a physical file directly, or materializes a mounted archive entry first. */
    public void openExternally(Path path, Consumer<Exception> completed) {
        openOnWorker(() -> {
            Path file = physical(path);
            if (isWindowsExecutable(file) && Files.isRegularFile(file)) {
                // AWT's document opener rejects executables on current Windows JDKs.
                WindowsShellExecute.open(file);
            } else {
                Desktop.getDesktop().open(file.toFile());
            }
        }, completed);
    }

    /** Whether the Windows file manager is available on this platform. */
    public static boolean canOpenInExplorer() {
        return WindowsNative.supported();
    }

    /** Opens a directory in Explorer, or selects a file in its containing folder. */
    public void openInExplorer(Path path, Consumer<Exception> completed) {
        openOnWorker(() -> {
            Path target = path.toAbsolutePath();
            if (Files.readAttributes(target, BasicFileAttributes.class).isDirectory()) {
                Desktop.getDesktop().open(target.toFile());
            } else {
                Path explorer = Path.of(System.getenv("SystemRoot"), "explorer.exe");
                // Explorer treats commas in the command line as separators, even without spaces.
                new ProcessBuilder(explorer.toString(), "/select,", "\"" + target + "\"").start();
            }
        }, completed);
    }

    private void openOnWorker(CheckedRunnable action, Consumer<Exception> completed) {
        worker.execute(() -> {
            Exception failure = null;
            try {
                action.run();
            } catch (Exception e) {
                failure = e;
            }
            Exception error = failure;
            SwingUtilities.invokeLater(() -> completed.accept(error));
        });
    }

    /** Whether the desktop provides the application picker. */
    public static boolean canChooseApp() {
        return WindowsOpenWith.supported();
    }

    /**
     * Shows the shell's application picker for a file. The native dialog is modal, so it runs on
     * its own thread rather than blocking the queued file operations.
     */
    public void chooseAppAndOpen(Path path, Consumer<Exception> completed) {
        Thread thread = new Thread(() -> {
            Exception failure = null;
            try {
                Path file = physical(path);
                if (canChooseApp()) {
                    WindowsOpenWith.open(file);
                } else {
                    // Other desktops have no equivalent picker; use their default application.
                    Desktop.getDesktop().open(file.toFile());
                }
            } catch (Throwable e) {
                failure = e instanceof Exception exception ? exception : new IOException(e);
            }
            Exception error = failure;
            SwingUtilities.invokeLater(() -> completed.accept(error));
        }, "danaan-open-with");
        thread.setDaemon(true);
        thread.start();
    }

    /** Whether the elevated launch is available for this file on this platform. */
    public static boolean canRunAs(Path path) {
        return isWindowsExecutable(path);
    }

    private static boolean isWindowsExecutable(Path path) {
        return WindowsNative.supported() && WINDOWS_EXECUTABLES.contains(PathUtil.extension(path));
    }

    /**
     * Launches a file with administrator privileges through the Windows shell's {@code runas} verb.
     * Archive entries are materialized first so the shell receives a real file.
     */
    public void runAs(Path path, Consumer<Exception> completed) {
        Thread thread = new Thread(() -> {
            Exception failure = null;
            try {
                if (!canRunAs(path)) {
                    throw new IllegalStateException("Administrator launch is available only for executables on Windows");
                }
                WindowsShellExecute.runAs(physical(path));
            } catch (Throwable e) {
                failure = e instanceof Exception exception ? exception : new IOException(e);
            }
            Exception error = failure;
            SwingUtilities.invokeLater(() -> completed.accept(error));
        }, "danaan-run-as");
        thread.setDaemon(true);
        thread.start();
    }

    private static Path physical(Path path) throws IOException {
        return FileBrowser.archiveLocation(path) == null ? path : materialize(path);
    }

    /** Copies a mounted entry to a temporary file for a player or application that needs a real path. */
    public static Path materialize(Path path) throws IOException {
        String name = path.getFileName() == null ? "file" : path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        String suffix = dot > 0 ? name.substring(dot) : ".tmp";
        Path temporary = Files.createTempFile("danaan-", suffix);
        try {
            Files.copy(path, temporary, StandardCopyOption.REPLACE_EXISTING);
            temporary.toFile().deleteOnExit();
            return temporary;
        } catch (IOException | RuntimeException e) {
            try {
                Files.deleteIfExists(temporary);
            } catch (IOException cleanupFailure) {
                e.addSuppressed(cleanupFailure);
            }
            throw e;
        }
    }

    private Folder sources(List<Path> paths) {
        Folder folder = Locator.folder();
        for (Path path : paths) {
            folder.add(Locator.locate(path));
        }
        return folder;
    }

    private static Function<Option, Option> conflict(boolean replace) {
        return option -> replace ? option.replaceExisting() : option.skipExisting();
    }

    private void run(Listener listener, java.util.function.Supplier<kiss.Signal<Progress>> operation) {
        run(listener, operation, () -> {
        });
    }

    @FunctionalInterface
    private interface CheckedRunnable {
        void run() throws Exception;
    }

    /** Runs a psychopath operation as a task body, forwarding its progress into the task context. */
    private void runTask(TaskContext context, java.util.function.Supplier<kiss.Signal<Progress>> operation,
            CheckedRunnable afterSuccess) throws Exception {
        Exception[] failure = new Exception[1];
        try {
            operation.get().to(progress -> report(context, progress),
                    error -> failure[0] = error instanceof Exception exception ? exception : new RuntimeException(error),
                    () -> {
                    });
        } catch (RuntimeException error) {
            failure[0] = error;
        }
        context.checkCancelled();
        if (failure[0] == null) {
            afterSuccess.run();
        }
        if (failure[0] != null) {
            throw failure[0];
        }
    }

    /** Converts psychopath's progress record into task progress and checks for cancellation. */
    private static void report(TaskContext context, Progress progress) {
        if (progress == null) {
            context.progress(-1, -1, "処理中…");
            return;
        }
        long size = progress.totalSize;
        long done = size > 0 ? progress.completedSize() : progress.completedFiles();
        long total = size > 0 ? size : progress.totalFiles;
        // Deletions carry no size, so the size segment is only worth showing when it is meaningful.
        String counts = String.format(Locale.ROOT, "%1$d / %2$d", progress.completedFiles(), progress.totalFiles);
        String sizes = size > 0
                ? String.format(Locale.ROOT, "%1$s / %2$s", SizeFormat.format(progress.completedSize()),
                        SizeFormat.format(size))
                : null;
        // Psychopath tags each progress event with the entry it is working on. Keep that name apart
        // from the counts so every view can decide how to present it.
        String item = progress.location == null ? null : progress.location.name();
        context.item(item);
        context.secondary(sizes);
        context.progress(done, total, counts);
        context.checkCancelled();
    }

    private void run(Listener listener, java.util.function.Supplier<kiss.Signal<Progress>> operation,
            Runnable afterSuccess) {
        worker.execute(() -> {
            Exception[] failure = new Exception[1];
            try {
                operation.get().to(progress -> SwingUtilities.invokeLater(() -> listener.progress(progress)),
                        error -> failure[0] = error instanceof Exception exception ? exception : new RuntimeException(error),
                        () -> {
                        });
            } catch (Exception e) {
                failure[0] = e;
            }
            if (failure[0] == null) {
                try {
                    afterSuccess.run();
                } catch (Exception e) {
                    failure[0] = e;
                }
            }
            Exception error = failure[0];
            SwingUtilities.invokeLater(() -> listener.done(error));
        });
    }

    /**
     * Psychopath removes empty directories during traversal. Capture the source directory layout
     * before transfer (move may remove it), then restore it after a successful transfer.
     */
    private static void captureDirectories(List<Path> sources, Path target, List<Path> directories)
            throws IOException {
        Files.createDirectories(target);
        for (Path source : sources) {
            if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
                Path name = source.getFileName();
                if (name == null) {
                    continue;
                }
                Path destination = target.resolve(name);
                Files.walkFileTree(source, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes) {
                        directories.add(destination.resolve(source.relativize(directory)));
                        return FileVisitResult.CONTINUE;
                    }
                });
            }
        }
    }

    private static void restoreDirectories(List<Path> directories, boolean replace) throws IOException {
        List<Path> blocked = new ArrayList<>();
        for (Path directory : directories) {
            if (blocked.stream().anyMatch(directory::startsWith)) {
                continue;
            }
            if (Files.exists(directory) && !Files.isDirectory(directory)) {
                if (!replace) {
                    blocked.add(directory);
                    continue;
                }
                Files.delete(directory);
            }
            Files.createDirectories(directory);
        }
    }

    /** Receives byte-level transfer progress from the chunked copy/move engine. */
    private interface ProgressSink {
        ProgressSink NONE = new ProgressSink() {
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

        void transferred(long bytes);

        void itemStarted(String item);

        void fileDone(String item);
    }

    /** Reports chunked progress to a task context, throttled so chunk callbacks stay cheap. */
    private static final class TaskProgressSink implements ProgressSink {

        private final TaskContext context;

        private final long totalBytes;

        private final int totalFiles;

        private final AtomicLong bytes = new AtomicLong();

        private final AtomicInteger files = new AtomicInteger();

        private volatile String item;

        private final long startNanos = System.nanoTime();

        private volatile long lastReport;

        private long lastTimesSecond = -1;

        TaskProgressSink(TaskContext context, List<Path> sources) throws IOException {
            this.context = context;
            long[] totals = totals(context, sources);
            this.totalBytes = totals[0];
            this.totalFiles = (int) totals[1];
            // Switch the toast from indeterminate to a determinate 0% as soon as the totals are in.
            report(true);
        }

        @Override
        public void transferred(long delta) {
            context.checkCancelled();
            if (delta <= 0) {
                return;
            }
            bytes.addAndGet(delta);
            report(false);
        }

        @Override
        public void itemStarted(String name) {
            item = name;
            report(false);
        }

        @Override
        public void fileDone(String name) {
            item = name;
            files.incrementAndGet();
            report(false);
        }

        /** Reports the final state, including any bytes skipped over existing destinations. */
        void finish() {
            bytes.set(totalBytes);
            files.set(totalFiles);
            report(true);
        }

        private void report(boolean force) {
            long now = System.nanoTime();
            if (!force && now - lastReport < TimeUnit.MILLISECONDS.toNanos(50)) {
                return;
            }
            lastReport = now;
            long done = Math.min(bytes.get(), totalBytes);
            context.item(item);
            context.secondary(totalBytes > 0 ? SizeFormat.format(done) + " / " + SizeFormat.format(totalBytes) : null);
            long elapsed = TimeUnit.NANOSECONDS.toSeconds(now - startNanos);
            double fraction = totalBytes > 0 ? (double) done / totalBytes
                    : totalFiles > 0 ? (double) files.get() / totalFiles : 0;
            // Times tick once a second together, so the remaining estimate does not jitter
            // with every progress report in between.
            if (force || elapsed != lastTimesSecond) {
                lastTimesSecond = elapsed;
                context.elapsed("経過 " + formatDuration(elapsed));
                context.remaining(elapsed >= 2 && fraction > 0 && fraction < 1
                        ? "残り 約" + formatDuration(Math.round(elapsed * (1 - fraction) / fraction))
                        : fraction >= 1 ? "残り 0:00" : "残り --:--");
            }
            context.progress(totalBytes > 0 ? done : files.get(), totalBytes > 0 ? totalBytes : Math.max(1, totalFiles),
                    files.get() + " / " + totalFiles);
        }
    }

    /** Formats a duration as {@code m:ss}, switching to {@code h:mm:ss} at an hour. */
    private static String formatDuration(long seconds) {
        long bounded = Math.max(0, seconds);
        long hours = bounded / 3600;
        long minutes = bounded % 3600 / 60;
        long secs = bounded % 60;
        return hours > 0 ? hours + ":" + String.format(Locale.ROOT, "%02d:%02d", minutes, secs)
                : minutes + ":" + String.format(Locale.ROOT, "%02d", secs);
    }

    /** Sums the byte and file totals of the sources, reporting the scan count while it walks. */
    private static long[] totals(TaskContext context, List<Path> sources) throws IOException {
        long[] totals = new long[2];
        long[] lastReport = {0};
        for (Path source : sources) {
            if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
                Files.walkFileTree(source, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                        totals[0] += attributes.size();
                        totals[1]++;
                        long now = System.nanoTime();
                        if (now - lastReport[0] >= TimeUnit.MILLISECONDS.toNanos(150)) {
                            lastReport[0] = now;
                            context.progress(-1, -1, "集計中… " + totals[1] + "件");
                        }
                        return FileVisitResult.CONTINUE;
                    }
                });
            } else {
                totals[0] += Files.readAttributes(source, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS)
                        .size();
                totals[1]++;
            }
        }
        return totals;
    }

    private static Path childOf(Path target, Path source) throws IOException {
        Path name = source.getFileName();
        if (name == null) {
            throw new IOException("Cannot transfer: " + source);
        }
        return target.resolve(name);
    }

    /** Moves one tree onto its explicit destination, children first-phased by a snapshot listing. */
    private static void moveTree(Path source, Path destination, boolean replace, boolean skipExisting,
            ProgressSink sink) throws IOException {
        if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
            if (Files.exists(destination) && !Files.isDirectory(destination, LinkOption.NOFOLLOW_LINKS)) {
                if (!replace) {
                    if (skipExisting) {
                        return;
                    }
                    throw new IOException("Destination already exists: " + destination);
                }
                Files.delete(destination);
            }
            Files.createDirectories(destination);
            List<Path> children;
            try (var stream = Files.list(source)) {
                children = stream.toList();
            }
            for (Path child : children) {
                moveTree(child, destination.resolve(child.getFileName()), replace, skipExisting, sink);
            }
            try {
                Files.delete(source);
            } catch (DirectoryNotEmptyException notEmpty) {
                // Skipped leftovers stay behind; anything else means the move did not finish.
                if (!skipExisting) {
                    throw notEmpty;
                }
            }
        } else {
            sink.itemStarted(source.getFileName() == null ? source.toString() : source.getFileName().toString());
            moveFile(source, destination, replace, skipExisting, sink);
            sink.fileDone(source.getFileName() == null ? source.toString() : source.getFileName().toString());
        }
    }

    /**
     * Moves one file: an atomic rename within one store, otherwise a chunked copy (reporting
     * bytes along the way) followed by deleting the source.
     */
    private static long moveFile(Path source, Path destination, boolean replace, boolean skipExisting,
            ProgressSink sink) throws IOException {
        if (Files.exists(destination) && !replace) {
            if (skipExisting) {
                return 0;
            }
            throw new FileAlreadyExistsException(destination.toString());
        }
        if (destination.getParent() != null) {
            Files.createDirectories(destination.getParent());
        }
        long size = Files.readAttributes(source, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).size();
        if (Files.isSymbolicLink(source)) {
            moveLink(source, destination, replace);
            sink.transferred(size);
            return size;
        }
        try {
            if (replace) {
                Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } else {
                Files.move(source, destination, StandardCopyOption.ATOMIC_MOVE);
            }
            sink.transferred(size);
            return size;
        } catch (AtomicMoveNotSupportedException crossStore) {
            long copied = copyFile(source, destination, true, false, sink);
            Files.delete(source);
            return copied;
        }
    }

    /** Moves a symbolic link itself, retrying without attributes where unsupported. */
    private static void moveLink(Path source, Path destination, boolean replace) throws IOException {
        try {
            if (replace) {
                Files.move(source, destination, StandardCopyOption.COPY_ATTRIBUTES,
                        StandardCopyOption.REPLACE_EXISTING);
            } else {
                Files.move(source, destination, StandardCopyOption.COPY_ATTRIBUTES);
            }
        } catch (UnsupportedOperationException unsupported) {
            if (replace) {
                Files.move(source, destination, StandardCopyOption.REPLACE_EXISTING);
            } else {
                Files.move(source, destination);
            }
        }
    }

    /**
     * Copies one file in chunks, reporting transferred bytes as they land. An existing
     * destination is either overwritten ({@code replace}), skipped ({@code skipExisting}), or an
     * error.
     */
    private static long copyFile(Path source, Path destination, boolean replace, boolean skipExisting,
            ProgressSink sink) throws IOException {
        if (Files.isSymbolicLink(source)) {
            if (replace) {
                Files.copy(source, destination, StandardCopyOption.COPY_ATTRIBUTES,
                        StandardCopyOption.REPLACE_EXISTING);
            } else {
                Files.copy(source, destination, StandardCopyOption.COPY_ATTRIBUTES);
            }
            long size = Files.readAttributes(source, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS).size();
            sink.transferred(size);
            return size;
        }
        if (Files.exists(destination) && !replace) {
            if (skipExisting) {
                return 0;
            }
            throw new FileAlreadyExistsException(destination.toString());
        }
        if (destination.getParent() != null) {
            Files.createDirectories(destination.getParent());
        }
        long total = 0;
        try {
            try (FileChannel input = FileChannel.open(source, StandardOpenOption.READ);
                    FileChannel output = FileChannel.open(destination, StandardOpenOption.WRITE,
                            StandardOpenOption.CREATE,
                            replace ? StandardOpenOption.TRUNCATE_EXISTING : StandardOpenOption.CREATE_NEW)) {
                long size = input.size();
                long position = 0;
                while (position < size) {
                    long moved = input.transferTo(position, Math.min(size - position, TRANSFER_CHUNK), output);
                    if (moved <= 0) {
                        ByteBuffer buffer = ByteBuffer.allocate(64 * 1024);
                        int read = input.read(buffer, position);
                        if (read < 0) {
                            break;
                        }
                        buffer.flip();
                        while (buffer.hasRemaining()) {
                            output.write(buffer);
                        }
                        moved = read;
                    }
                    position += moved;
                    total += moved;
                    sink.transferred(moved);
                }
            }
        } catch (ClosedByInterruptException interrupted) {
            // Cancellation interrupts the channel; report it as a cancellation, not a failure.
            throw new CancellationException();
        }
        try {
            Files.setLastModifiedTime(destination, Files.getLastModifiedTime(source));
        } catch (IOException ignored) {
            // Timestamps are best-effort on some providers.
        }
        return total;
    }

    private static void copyTree(Path source, Path destination, boolean replace, boolean skipExisting,
            ProgressSink sink) throws IOException {
        boolean existed = Files.exists(destination);
        try {
            if (Files.isDirectory(source, LinkOption.NOFOLLOW_LINKS)) {
                if (existed && !Files.isDirectory(destination)) {
                    if (!replace) {
                        if (skipExisting) {
                            return;
                        }
                        throw new IOException("Destination already exists: " + destination);
                    }
                    Files.delete(destination);
                }
                Files.walkFileTree(source, new SimpleFileVisitor<>() {
                    @Override
                    public FileVisitResult preVisitDirectory(Path directory, BasicFileAttributes attributes)
                            throws IOException {
                        Files.createDirectories(destination.resolve(source.relativize(directory)));
                        return FileVisitResult.CONTINUE;
                    }

                    @Override
                    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                        Path output = destination.resolve(source.relativize(file));
                        sink.itemStarted(file.getFileName().toString());
                        copyFile(file, output, replace, skipExisting, sink);
                        sink.fileDone(file.getFileName().toString());
                        return FileVisitResult.CONTINUE;
                    }
                });
            } else {
                sink.itemStarted(source.getFileName() == null ? source.toString() : source.getFileName().toString());
                copyFile(source, destination, replace, skipExisting, sink);
                sink.fileDone(source.getFileName() == null ? source.toString() : source.getFileName().toString());
            }
        } catch (Exception error) {
            if (!existed) {
                deleteTree(destination);
            }
            throw error;
        }
    }

    private static void deleteTree(Path path) {
        try {
            if (Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                try (var children = Files.list(path)) {
                    for (Path child : children.toList()) {
                        deleteTree(child);
                    }
                }
            }
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
            // Best-effort cleanup of an incomplete copy.
        }
    }
}
