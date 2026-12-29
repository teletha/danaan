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
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.Consumer;

import javax.swing.SwingUtilities;

import kiss.I;
import laevatain.task.Task;
import laevatain.task.TaskContext;
import psychopath.Folder;
import psychopath.Location;
import psychopath.Locator;
import psychopath.Option;
import psychopath.Progress;
import psychopath.Transfer;
import psychopath.TransferReport;
import tuatha.de.danaan.util.PathUtil;
import tuatha.de.danaan.util.SizeFormat;

/** File operations for the file manager: chunked copy/move with byte progress, plus psychopath delete/pack. */
public final class FileOperations {

    private static final Set<String> WINDOWS_EXECUTABLES = Set.of("exe", "com");

    /** How many extra tries a file gets when the storage shrugs. */
    private static final int RETRIES = 2;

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
        run(listener, () -> transfer(sources, target, Transfer.Mode.COPY, replace).progress());
    }

    /** Copies each source to its explicit destination, used when a copy needs a new name. */
    public void copyAs(List<Path> sources, List<Path> destinations, boolean replace, Listener listener) {
        run(listener, () -> transfer(sources, destinations, Transfer.Mode.COPY, replace).progress());
    }

    public void move(List<Path> sources, Path target, boolean replace, Listener listener) {
        run(listener, () -> transfer(sources, target, Transfer.Mode.MOVE, replace).progress());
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

    /**
     * Saves a picture copied to the clipboard as a new PNG file in the folder on the operation
     * thread.
     *
     * @param image the clipboard picture
     * @param folder the destination folder
     * @param completed receives the created file, or null when the image could not be written
     */
    public void saveClipboardImage(BufferedImage image, Path folder, Consumer<Path> completed) {
        worker.execute(() -> {
            Path saved = null;
            try {
                saved = ClipboardImage.save(image, folder);
            } catch (Exception e) {
                I.warn("danaan", e);
            }
            Path result = saved;
            SwingUtilities.invokeLater(() -> completed.accept(result));
        });
    }

    /** Writes the selected paths into a ZIP archive. */
    public void pack(List<Path> sources, Path archive, Listener listener) {        run(listener, () -> {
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
        return Task.of("ファイルをコピー", context -> {
            run(context, transfer(sources, target, Transfer.Mode.COPY, replace));
            return null;
        });
    }

    /** Creates a cancellable task which copies sources to their explicit destinations. */
    public Task<Void> copyAsTask(List<Path> sources, List<Path> destinations, boolean replace) {
        return Task.of("ファイルをコピー", context -> {
            run(context, transfer(sources, destinations, Transfer.Mode.COPY, replace));
            return null;
        });
    }

    /** Creates a cancellable task which moves sources to their explicit destinations. */
    public Task<Void> moveAsTask(List<Path> sources, List<Path> destinations, boolean replace) {
        return Task.of("ファイルを移動", context -> {
            run(context, transfer(sources, destinations, Transfer.Mode.MOVE, replace));
            return null;
        });
    }

    /** Creates a cancellable move task. */
    public Task<Void> moveTask(List<Path> sources, Path target, boolean replace) {
        return Task.of("ファイルを移動", context -> {
            run(context, transfer(sources, target, Transfer.Mode.MOVE, replace));
            return null;
        });
    }

    /**
     * Runs a transfer as a task body. The engine stops when the task is cancelled, and a file which
     * could not be sent surfaces as the task's error rather than being swallowed.
     */
    private static void run(TaskContext context, Transfer transfer) throws Exception {
        Exception[] failure = new Exception[1];
        transfer.measuring(found -> context.progress(-1, -1, "集計中… " + found + "件")).stopWhen(context::isCancelled)
                .progress().to(new TaskProgress(context),
                        error -> failure[0] = error instanceof Exception exception ? exception : new RuntimeException(error),
                        () -> {
                        });
        context.checkCancelled();
        if (failure[0] != null) {
            throw failure[0];
        }
        TransferReport report = transfer.result();
        if (report != null && !report.failed().isEmpty()) {
            // Everything which did arrive has arrived. What is left is worth naming, and worth sending
            // again on its own.
            List<Path> failed = report.failed().keySet().stream()
                    .map(location -> location.asJavaPath().toAbsolutePath().normalize()).toList();
            throw new TransferException(failed, report.failed().values().iterator().next());
        }
    }

    /**
     * A task which sends again only the sources a previous transfer could not. A failed file may sit
     * deeper than what was selected, so each one is traced back to the source it came under and given
     * the destination that source was planned to reach.
     */
    public Task<Void> retryTask(FileTransfer.Plan plan, TransferException failure) {
        List<Path> sources = new ArrayList<>();
        List<Path> destinations = new ArrayList<>();
        List<Path> requested = plan.sources();
        List<Path> targets = plan.destinations();
        for (Path failed : failure.failed()) {
            for (int index = 0; index < requested.size() && index < targets.size(); index++) {
                Path root = requested.get(index).toAbsolutePath().normalize();
                if (failed.startsWith(root)) {
                    sources.add(failed);
                    destinations.add(targets.get(index).resolve(root.relativize(failed).toString()));
                    break;
                }
            }
        }

        return plan.mode() == FileTransfer.Mode.MOVE ? moveAsTask(sources, destinations, true)
                : copyAsTask(sources, destinations, true);
    }

    /** Sends every source into {@code target}, where each keeps its own name. */
    public static Transfer transfer(List<Path> sources, Path target, Transfer.Mode mode, boolean replace) {
        return Transfer.of(locations(sources)).to(Locator.directory(target)).mode(mode).option(conflict(replace))
                .keepEmptyDirectories().retry(RETRIES);
    }

    /** Sends every source to the destination planned for it, which is how a rename travels. */
    public static Transfer transfer(List<Path> sources, List<Path> destinations, Transfer.Mode mode,
            boolean replace) {
        List<Path> requested = List.copyOf(sources);
        List<Path> targets = List.copyOf(destinations);
        if (requested.size() != targets.size()) {
            throw new IllegalArgumentException("sources and destinations must have the same size");
        }
        List<Transfer.Route> routes = new ArrayList<>(requested.size());
        for (int index = 0; index < requested.size(); index++) {
            routes.add(new Transfer.Route(Locator.locate(requested.get(index)), Locator.locate(targets.get(index))));
        }

        return Transfer.routes(routes).mode(mode).option(conflict(replace)).keepEmptyDirectories().retry(RETRIES);
    }

    /**
     * Creates a cancellable task which runs a transfer the caller assembled. Handing the {@link Transfer}
     * over rather than building one inside lets the caller read {@link Transfer#units()} while the task
     * runs, which is what the progress notice expands into.
     *
     * @param title    A title for the task.
     * @param transfer A prepared transfer.
     * @return
     */
    public Task<Void> transferTask(String title, Transfer transfer) {
        return Task.of(title, context -> {
            run(context, transfer);
            return null;
        });
    }

    /**
     * <p>
     * A transfer which arrived at its destination except for some of its files. The files which did not
     * make it are kept here so the caller can send only those again, which on a share that dropped a
     * request costs a second rather than a restart.
     * </p>
     */
    public static final class TransferException extends IOException {
        private static final long serialVersionUID = 1L;

        private final List<Path> failed;

        TransferException(List<Path> failed, Throwable cause) {
            super(failed.size() + " 件を転送できません: " + failed.getFirst().getFileName(), cause);
            this.failed = List.copyOf(failed);
        }

        /** The sources which never arrived, in the order they were asked for. */
        public List<Path> failed() {
            return failed;
        }

        public int count() {
            return failed.size();
        }
    }

    private static List<Location> locations(List<Path> paths) {
        return paths.stream().map(Locator::locate).toList();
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
        return renameTask(changes, FileRename::apply);
    }

    @FunctionalInterface
    public interface RenameOperation {
        void rename(List<FileRename.Change> changes) throws IOException;
    }

    public Task<Void> renameTask(List<FileRename.Change> changes, RenameOperation operation) {
        List<FileRename.Change> requested = List.copyOf(changes);
        return Task.of("名前を変更", context -> {
            context.checkCancelled();
            operation.rename(requested);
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

    /** Runs a psychopath operation on the operation thread, publishing its progress to the listener. */
    private void run(Listener listener, java.util.function.Supplier<kiss.Signal<Progress>> operation) {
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
            Exception error = failure[0];
            SwingUtilities.invokeLater(() -> listener.done(error));
        });
    }

    /** Reports a transfer's progress to a task, with times which tick once a second. */
    private static final class TaskProgress implements Consumer<Progress> {

        private final TaskContext context;

        private final long startNanos = System.nanoTime();

        private long lastTimesSecond = -1;

        TaskProgress(TaskContext context) {
            this.context = context;
        }

        @Override
        public void accept(Progress progress) {
            long size = progress.totalSize;
            long done = size > 0 ? progress.completedSize() : progress.completedFiles();
            long total = size > 0 ? size : progress.totalFiles;
            int moving = progress.inflightFiles();
            String name = progress.location == null ? null : progress.location.name();
            // Several files move at once; naming the longest-running one and saying how many others are
            // along with it is truer than naming whichever started last.
            context.item(name == null ? null
                    : 1 < moving ? name + " ほか " + (moving - 1) + " 件"
                    : name);
            // A deletion carries no size, so the byte segment is only worth showing when there is one.
            context.secondary(size > 0
                    ? SizeFormat.format(progress.completedSize()) + " / " + SizeFormat.format(size)
                    : null);
            long elapsed = TimeUnit.NANOSECONDS.toSeconds(System.nanoTime() - startNanos);
            double fraction = total > 0 ? (double) done / total : 0;
            // Times tick once a second together, so the remaining estimate does not jitter with
            // every progress report in between.
            if (elapsed != lastTimesSecond) {
                lastTimesSecond = elapsed;
                context.elapsed("経過 " + formatDuration(elapsed));
                context.remaining(elapsed >= 2 && fraction > 0 && fraction < 1
                        ? "残り 約" + formatDuration(Math.round(elapsed * (1 - fraction) / fraction))
                        : fraction >= 1 ? "残り 0:00" : "残り --:--");
            }
            context.progress(done, Math.max(1, total),
                    "完了 " + progress.completedFiles() + " / " + progress.totalFiles);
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
}
