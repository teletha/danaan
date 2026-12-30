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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

import javax.swing.SwingUtilities;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.lib.BranchTrackingStatus;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.Repository;

import laevatain.task.Task;
import laevatain.task.TaskContext;
import laevatain.task.TaskState;
import laevatain.task.VirtualThreadPool;
import tuatha.de.danaan.setting.GitSyncSettings;
import tuatha.de.danaan.sync.GitRepositoryActions.Head;
import tuatha.de.danaan.sync.GitSyncEngine.Conflict;
import tuatha.de.danaan.sync.GitSyncEngine.Pending;

/**
 * Runs automatic synchronization and publishes its results to the UI.
 *
 * <p>
 * The periodic pass only pulls: it fetches the remote and integrates it, leaving local changes
 * uncommitted and unpushed. A manual pass ({@link #syncNow()}) commits local changes, fetches,
 * integrates and pushes. Conflicts are saved to {@link GitSyncPending}; the user only chooses a
 * side per file, after which the next pass finishes the merge and push automatically.
 * </p>
 */
public final class GitSyncService {

    /** One result for a single repository. */
    public record Result(Path repository, String branch, Outcome outcome, int behind, String detail,
            List<Conflict> conflicts) {
        public Result {
            conflicts = List.copyOf(conflicts);
        }
    }

    /** The outcome of one repository in a pass. */
    public enum Outcome {
        SYNCED, PUSHED, RESTORED, UP_TO_DATE, SKIPPED, FAILED, CONFLICT
    }

    /** The complete outcome of one synchronization pass. */
    public record Report(Instant startedAt, Instant finishedAt, int updated, int upToDate, int skipped, int failed,
            int conflicts, List<Result> results) {
        public Report {
            results = List.copyOf(results);
        }

        public int synced() {
            return updated;
        }
    }

    /** The remote and full ref name of a tracking branch. */
    public record RemoteBranch(String remote, String ref) {
        public String displayName() {
            return remote + "/" + Repository.shortenRefName(ref);
        }
    }

    /** The current state of one repository, including pending conflicts. */
    public record RepositoryStatus(Path path, String branch, String head, int ahead, int behind, Set<String> changedPaths,
            Set<String> untrackedPaths, RemoteBranch remoteBranch, List<String> pushRemotes, boolean clean,
            boolean trackingKnown, String state, String error) {
        public RepositoryStatus {
            changedPaths = Set.copyOf(changedPaths);
            untrackedPaths = Set.copyOf(untrackedPaths);
            pushRemotes = List.copyOf(pushRemotes);
        }

        public int modified() {
            return changedPaths.size();
        }

        public int untracked() {
            return untrackedPaths.size();
        }

        public boolean upstream() {
            return remoteBranch != null;
        }

        public String upstreamBranch() {
            return upstream() ? remoteBranch.displayName() : "";
        }

        public List<Conflict> conflicts() {
            Pending pending = pending();
            return pending == null ? List.of() : pending.conflicts();
        }

        public boolean needsDecision() {
            return !conflicts().isEmpty();
        }

        public String pendingId() {
            String id = GitSyncPending.get(path);
            return id != null && trackingKnown && ahead == 0 && behind == 0
                    && GitSyncPending.belongsToBranch(path, id, branch) ? null : id;
        }

        private Pending pending() {
            String id = pendingId();
            return id == null ? null : GitSyncPending.load(path, id);
        }
    }

    /** Receives synchronization state on the event dispatch thread. */
    public interface Listener {
        void syncStarted();

        void syncFinished(Report report);
    }

    private static final List<Listener> LISTENERS = new CopyOnWriteArrayList<>();

    private static final ScheduledExecutorService SCHEDULER = Executors.newSingleThreadScheduledExecutor(runnable -> daemon(runnable,
            "danaan-git-sync-scheduler"));

    /** The pass currently running, so it can be cancelled when the service stops. */
    private static volatile Task<?> current;

    /** The scheduled pass, manual pass and conflict decisions share the same Git working trees. */
    private static final Object REPOSITORY_WRITE_LOCK = new Object();

    private static final AtomicBoolean STARTED = new AtomicBoolean();

    private static final AtomicBoolean RUNNING = new AtomicBoolean();

    private static volatile ScheduledFuture<?> scheduled;

    private static volatile Report lastReport;

    private GitSyncService() {
    }

    /** Starts the scheduler. An immediate pull runs only when automatic sync is already enabled. */
    public static void start() {
        if (!STARTED.compareAndSet(false, true)) {
            return;
        }
        GitSyncSettings.get().enabled.observe().to(ignored -> schedule());
        GitSyncSettings.get().intervalHours.observe().to(ignored -> schedule());
        schedule();
        if (GitSyncSettings.get().enabled.get()) {
            launch(true, GitSyncService::pullConfiguredRoot);
        }
    }

    /** Stops the scheduler and any running synchronization. */
    public static void stop() {
        STARTED.set(false);
        synchronized (GitSyncService.class) {
            if (scheduled != null) {
                scheduled.cancel(false);
                scheduled = null;
            }
        }
        SCHEDULER.shutdownNow();
        Task<?> runningTask = current;
        if (runningTask != null) {
            runningTask.cancel();
        }
        RUNNING.set(false);
    }

    /** Runs a synchronization immediately, even when automatic sync is disabled. */
    public static void syncNow() {
        if (STARTED.get()) {
            launch(false, GitSyncService::runConfiguredRoot);
        }
    }

    /** Saves a side decision and immediately resumes the pending merge. */
    public static void choose(Path repository, String path, GitSyncEngine.Side side) {
        if (!STARTED.get()) {
            return;
        }
        launch(false, context -> {
            try {
                context.checkCancelled();
                GitSyncPending.choose(repository, path, side);
                return report(java.util.List.of(GitSyncEngine.synchronize(repository)));
            } catch (IOException error) {
                return failedReport(error);
            }
        });
    }

    public static boolean isRunning() {
        return RUNNING.get();
    }

    public static Report lastReport() {
        return lastReport;
    }

    public static Path logFile() {
        return GitSyncLog.get().file();
    }

    public static String message(Throwable error) {
        String text = error == null ? null : error.getMessage();
        return text == null || text.isBlank() ? error.getClass().getSimpleName() : text;
    }

    public static void addListener(Listener listener) {
        if (listener != null) {
            LISTENERS.add(listener);
        }
    }

    public static void removeListener(Listener listener) {
        LISTENERS.remove(listener);
    }

    private static synchronized void schedule() {
        if (scheduled != null) {
            scheduled.cancel(false);
            scheduled = null;
        }
        if (!STARTED.get() || !GitSyncSettings.get().enabled.get()) {
            return;
        }
        long delay = Duration.ofHours(Math.max(1, GitSyncSettings.get().intervalHours.get())).toMillis();
        scheduled = SCHEDULER.scheduleAtFixedRate(GitSyncService::onTick, delay, delay, TimeUnit.MILLISECONDS);
    }

    private static void onTick() {
        if (!GitSyncSettings.get().enabled.get()) {
            GitSyncLog.get().note("Skipped scheduled sync: disabled");
            return;
        }
        launch(true, GitSyncService::pullConfiguredRoot);
    }

    private static void launch(boolean scheduledRun, Function<TaskContext, Report> operation) {
        if (!RUNNING.compareAndSet(false, true)) {
            if (scheduledRun) {
                GitSyncLog.get().note("Skipped scheduled sync: the previous pass is still running");
            }
            return;
        }
        notifyStarted();
        Task<Report> task = Task.of(scheduledRun ? "Git 取得" : "Git 同期", context -> {
            try {
                return operation.apply(context);
            } finally {
                RUNNING.set(false);
            }
        });
        current = task;
        try {
            VirtualThreadPool.shared().submit(task).onDone(done -> {
                if (current != done) {
                    return;
                }
                current = null;
                Report report = done.state() == TaskState.SUCCEEDED ? done.result().join()
                        : failedReport(done.error());
                lastReport = report;
                GitSyncLog.get().append(report);
                notifyFinished(report);
            });
        } catch (RuntimeException error) {
            RUNNING.set(false);
            current = null;
            GitSyncLog.get().note("Skipped sync: the service is shutting down");
        }
    }

    private static Report runConfiguredRoot(TaskContext context) {
        return runConfiguredRoot(context, GitSyncEngine::synchronize);
    }

    /** The periodic pass: fetch and integrate the remote, never commit or push local work. */
    private static Report pullConfiguredRoot(TaskContext context) {
        return runConfiguredRoot(context, GitSyncEngine::pull);
    }

    private static Report runConfiguredRoot(TaskContext context, Function<Path, GitSyncEngine.Result> operation) {
        String configured = GitSyncSettings.get().root.get();
        if (configured == null || configured.isBlank()) {
            return new Report(Instant.now(), Instant.now(), 0, 0, 0, 0, 0, List.of());
        }
        try {
            List<Path> repositories = discover(Path.of(configured.trim()));
            synchronized (REPOSITORY_WRITE_LOCK) {
                List<GitSyncEngine.Result> results = new ArrayList<>();
                for (Path repository : repositories) {
                    context.checkCancelled();
                    context.progress(results.size() + 1, repositories.size(),
                            repository.getFileName() == null ? repository.toString() : repository.getFileName().toString());
                    results.add(operation.apply(repository));
                }
                return report(results);
            }
        } catch (CancellationException cancelled) {
            throw cancelled;
        } catch (IOException | RuntimeException error) {
            return failedReport(error);
        }
    }

    /** Whether any repository below {@code root} still has conflicts waiting for a decision. */
    public static boolean hasPendingDecisions(String root) {
        if (root == null || root.isBlank()) {
            return false;
        }
        try {
            for (Path repository : discover(Path.of(root.trim()))) {
                String id = GitSyncPending.get(repository);
                if (id != null && GitSyncPending.load(repository, id) != null) {
                    try (Git git = Git.open(repository.toFile())) {
                        if (!GitSyncEngine.isPendingObsolete(repository, git.getRepository(), id,
                                GitRepositoryActions.head(git.getRepository()).branch())) {
                            return true;
                        }
                    }
                }
            }
        } catch (IOException | RuntimeException ignored) {
            return false;
        }
        return false;
    }

    /** Reads the current state of every direct repository below the folder. */
    public static List<RepositoryStatus> scan(Path root) throws IOException {
        return scan(root, null);
    }

    /** Reads repository states, reporting each one and reacting to cancellation. */
    public static List<RepositoryStatus> scan(Path root, TaskContext context) throws IOException {
        if (root == null) {
            return List.of();
        }
        List<Path> directories = discover(root);
        List<RepositoryStatus> repositories = new ArrayList<>();
        for (Path directory : directories) {
            if (context != null) {
                context.checkCancelled();
            }
            repositories.add(scanRepository(directory));
            if (context != null) {
                context.progress(repositories.size(), directories.size(),
                        directory.getFileName() == null ? directory.toString() : directory.getFileName().toString());
            }
        }
        return repositories;
    }

    private static RepositoryStatus scanRepository(Path directory) {
        try (Git git = Git.open(directory.toFile())) {
            Repository repository = git.getRepository();
            String state = repository.getRepositoryState().name();
            Head head = GitRepositoryActions.head(repository);
            RemoteBranch upstream = GitRepositoryActions.upstream(repository, head.branch());
            int ahead = 0;
            int behind = 0;
            BranchTrackingStatus tracking = upstream == null ? null : BranchTrackingStatus.of(repository, head.branch());
            if (tracking != null) {
                ahead = tracking.getAheadCount();
                behind = tracking.getBehindCount();
            }
            Status status = git.status().call();
            return new RepositoryStatus(directory, head.branch(), head.commit(), ahead, behind, status.getUncommittedChanges(),
                    status.getUntracked(), upstream, GitRepositoryActions.pushRemotes(repository), status.isClean(),
                    tracking != null, state, null);
        } catch (IOException | GitAPIException | RuntimeException error) {
            return new RepositoryStatus(directory, "", null, 0, 0, Set.of(), Set.of(), null, List.of(), false, false,
                    "", message(error));
        }
    }

    /** The root itself when it is a repository, otherwise its direct repository children. */
    static List<Path> discover(Path root) throws IOException {
        Path normalized = root.toAbsolutePath().normalize();
        if (Files.exists(normalized.resolve(Constants.DOT_GIT))) {
            return List.of(normalized);
        }
        Set<Path> found = new LinkedHashSet<>();
        try (var children = Files.list(normalized)) {
            children.filter(Files::isDirectory).map(path -> path.toAbsolutePath().normalize())
                    .filter(path -> Files.exists(path.resolve(Constants.DOT_GIT))).sorted().forEach(found::add);
        }
        return List.copyOf(found);
    }

    private static Report report(List<GitSyncEngine.Result> engineResults) {
        Instant started = Instant.now();
        List<Result> results = new ArrayList<>();
        int updated = 0;
        int upToDate = 0;
        int conflicts = 0;
        int failed = 0;
        for (GitSyncEngine.Result engine : engineResults) {
            Outcome outcome = switch (engine.outcome()) {
            case SYNCED -> {
                updated++;
                yield Outcome.SYNCED;
            }
            case UP_TO_DATE -> {
                upToDate++;
                yield Outcome.UP_TO_DATE;
            }
            case CONFLICT -> {
                conflicts++;
                yield Outcome.CONFLICT;
            }
            case FAILED -> {
                failed++;
                yield Outcome.FAILED;
            }
            };
            results.add(new Result(engine.repository(), engine.branch(), outcome, 0, engine.detail(), engine.conflicts()));
        }
        return new Report(started, Instant.now(), updated, upToDate, conflicts, failed, conflicts, results);
    }

    private static Report failedReport(Throwable error) {
        Instant now = Instant.now();
        Result result = new Result(null, "", Outcome.FAILED, 0, message(error), List.of());
        return new Report(now, now, 0, 0, 0, 1, 0, List.of(result));
    }

    private static void notifyStarted() {
        SwingUtilities.invokeLater(() -> {
            for (Listener listener : LISTENERS) {
                try {
                    listener.syncStarted();
                } catch (RuntimeException ignored) {
                    // A broken listener must not break the synchronizer.
                }
            }
        });
    }

    private static void notifyFinished(Report report) {
        SwingUtilities.invokeLater(() -> {
            for (Listener listener : LISTENERS) {
                try {
                    listener.syncFinished(report);
                } catch (RuntimeException ignored) {
                    // A broken listener must not break the synchronizer.
                }
            }
        });
    }

    private static Thread daemon(Runnable runnable, String name) {
        Thread thread = new Thread(runnable, name);
        thread.setDaemon(true);
        return thread;
    }
}
