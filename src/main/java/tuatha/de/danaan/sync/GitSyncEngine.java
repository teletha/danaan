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

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.diff.DiffAlgorithm;
import org.eclipse.jgit.diff.RawText;
import org.eclipse.jgit.diff.RawTextComparator;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheBuilder;
import org.eclipse.jgit.dircache.DirCacheEntry;
import org.eclipse.jgit.lib.CommitBuilder;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.FileMode;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.ObjectInserter;
import org.eclipse.jgit.lib.PersonIdent;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryState;
import org.eclipse.jgit.merge.MergeAlgorithm;
import org.eclipse.jgit.merge.MergeFormatter;
import org.eclipse.jgit.merge.MergeResult;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.revwalk.RevTree;
import org.eclipse.jgit.revwalk.RevWalk;
import org.eclipse.jgit.transport.PushResult;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.eclipse.jgit.treewalk.CanonicalTreeParser;
import org.eclipse.jgit.treewalk.TreeWalk;
import org.eclipse.jgit.treewalk.filter.TreeFilter;
import org.eclipse.jgit.util.RawParseUtils;

import tuatha.de.danaan.sync.GitSyncService.RemoteBranch;

/**
 * Synchronizes the repositories registered.
 *
 * <p>
 * A full pass snapshots local changes into a local commit, fetches the remote, integrates it and
 * pushes the result. A pull pass fetches and integrates the remote only: it never commits the
 * working tree and never pushes, so background synchronization cannot publish local work. The
 * only operation left to the user after either pass is choosing "local" or "remote" for each file
 * whose conflicting lines cannot be merged mechanically.
 * </p>
 */
public final class GitSyncEngine {

    /** Which side of a conflicting file to keep. */
    public enum Side {
        LOCAL, REMOTE
    }

    /** A file the automatic merge could not resolve. The text fields show only the changed lines. */
    public record Conflict(String path, String local, String remote, boolean binary, boolean localExists,
            boolean remoteExists, boolean localDirectory, boolean remoteDirectory) {
    }

    /** What one pass did for one repository. */
    public enum Outcome {
        SYNCED, UP_TO_DATE, CONFLICT, FAILED
    }

    /** The result of one pass for one repository. */
    public record Result(Path repository, String branch, Outcome outcome, String detail, String commit, List<Conflict> conflicts) {
        public Result {
            conflicts = List.copyOf(conflicts);
        }
    }

    /** The complete result of one pass. */
    public record Report(Instant startedAt, Instant finishedAt, List<Result> results) {
        public Report {
            results = List.copyOf(results);
        }

        public int synced() {
            return count(Outcome.SYNCED);
        }

        public int upToDate() {
            return count(Outcome.UP_TO_DATE);
        }

        public int conflicts() {
            return count(Outcome.CONFLICT);
        }

        public int failed() {
            return count(Outcome.FAILED);
        }

        private int count(Outcome outcome) {
            int count = 0;
            for (Result result : results) {
                if (result.outcome() == outcome) {
                    count++;
                }
            }
            return count;
        }
    }

    /** A pending merge whose conflicting files need a side choice. */
    public record Pending(String repository, String branch, String localCommit, String remoteCommit, String message, List<Conflict> conflicts) {
        public Pending {
            conflicts = List.copyOf(conflicts);
        }
    }

    private GitSyncEngine() {
    }

    /** Synchronizes every registered repository. */
    static Report synchronize(Collection<Path> repositories) {
        Instant started = Instant.now();
        List<Result> results = new ArrayList<>();
        for (Path repository : repositories) {
            results.add(synchronize(repository));
        }
        return new Report(started, Instant.now(), results);
    }

    /** Pulls remote changes into every registered repository without committing or pushing. */
    static Report pull(Collection<Path> repositories) {
        Instant started = Instant.now();
        List<Result> results = new ArrayList<>();
        for (Path repository : repositories) {
            results.add(pull(repository));
        }
        return new Report(started, Instant.now(), results);
    }

    /** Pulls remote changes into one repository, leaving local changes uncommitted and unpushed. */
    static Result pull(Path directory) {
        try {
            return pullInternal(directory);
        } catch (IOException | GitAPIException error) {
            return failed(directory, message(error));
        }
    }

    private static Result pullInternal(Path directory) throws IOException, GitAPIException {
        try (Git git = Git.open(directory.toFile())) {
            Repository repository = git.getRepository();
            String problem = problem(repository);
            if (problem != null) {
                return failed(directory, problem);
            }
            String branch = Repository.shortenRefName(repository.getFullBranch());
            RemoteBranch upstream = GitRepositoryActions.upstream(repository, branch);
            if (upstream == null) {
                return failed(directory, "No upstream branch is configured");
            }
            if (pendingToResume(directory, repository, branch) != null) {
                // The decision records specific commits. Leave it for a manual pass instead of
                // invalidating it with a background fetch.
                return new Result(directory, branch, Outcome.UP_TO_DATE,
                        "A conflict decision is waiting; run a manual sync to finish it", null, List.of());
            }

            git.fetch().setRemote(upstream.remote()).setTimeout(60).setCredentialsProvider(new GitCredentials()).call();
            org.eclipse.jgit.lib.BranchTrackingStatus tracking = org.eclipse.jgit.lib.BranchTrackingStatus.of(repository, branch);
            String trackingName = tracking == null ? null : tracking.getRemoteTrackingBranch();
            ObjectId remote = trackingName == null ? null : repository.resolve(trackingName);
            if (remote == null) {
                return failed(directory, "The remote branch is missing");
            }
            ObjectId local = repository.resolve(Constants.HEAD);
            if (local == null) {
                return failed(directory, "This repository has no commit at HEAD");
            }
            if (local.equals(remote)) {
                return new Result(directory, branch, Outcome.UP_TO_DATE, "Up to date", null, List.of());
            }

            try (RevWalk walk = new RevWalk(repository)) {
                RevCommit localHead = walk.parseCommit(local);
                RevCommit remoteHead = walk.parseCommit(remote);

                // A pull has nothing to integrate when the remote is already an ancestor.
                if (walk.isMergedInto(remoteHead, localHead)) {
                    return new Result(directory, branch, Outcome.UP_TO_DATE, "Up to date", null, List.of());
                }

                // The local side is behind: fast-forward instead of writing an empty merge commit.
                if (walk.isMergedInto(localHead, remoteHead)) {
                    String blocked = blockedPath(repository, remoteHead.getTree());
                    if (blocked != null) {
                        return failed(directory, "An untracked or ignored file would be overwritten: " + blocked);
                    }
                    updateBranch(repository, branch, local, remote, remoteHead.getTree());
                    return new Result(directory, branch, Outcome.SYNCED, "Fast-forwarded to the remote", null,
                            List.of());
                }

                String message = commitMessage(git, localHead, remoteHead, null);
                Integration integration = integrate(repository, walk, localHead, remoteHead, null);
                if (integration.conflicts().isEmpty()) {
                    String blocked = blockedPath(repository, integration.tree());
                    if (blocked != null) {
                        return failed(directory, "An untracked or ignored file would be overwritten: " + blocked);
                    }
                    ObjectId merged = commit(repository, integration
                            .tree(), local, remote, message == null ? "chore(sync): pull remote changes" : message);
                    updateBranch(repository, branch, local, merged, integration.tree());
                    return new Result(directory, branch, Outcome.SYNCED, "Pulled remote changes", null, List.of());
                }
                if (message == null) {
                    message = "chore(sync): resolve merge conflicts";
                }
                GitSyncPending.save(directory, new Pending(directory.toString(), branch, local.name(), remote.name(), message, integration
                        .conflicts()));
                return new Result(directory, branch, Outcome.CONFLICT, "Choose local or remote for " + integration.conflicts()
                        .size() + " conflicting files", null, integration.conflicts());
            }
        }
    }

    /** Synchronizes one repository, resolving pending conflicts from settings first. */
    static Result synchronize(Path directory) {
        try {
            return synchronize(directory, null);
        } catch (IOException | GitAPIException error) {
            return failed(directory, message(error));
        }
    }

    private static Result synchronize(Path directory, String snapshotMessage) throws IOException, GitAPIException {
        try (Git git = Git.open(directory.toFile())) {
            Repository repository = git.getRepository();
            String problem = problem(repository);
            if (problem != null) {
                return failed(directory, problem);
            }
            String branch = Repository.shortenRefName(repository.getFullBranch());
            RemoteBranch upstream = GitRepositoryActions.upstream(repository, branch);
            if (upstream == null) {
                return failed(directory, "No upstream branch is configured");
            }

            String pending = pendingToResume(directory, repository, branch);
            if (pending != null) {
                return resolve(directory, pending, git, branch, upstream);
            }

            String localCommit = snapshot(git, branch, snapshotMessage);
            git.fetch().setRemote(upstream.remote()).setTimeout(60).setCredentialsProvider(new GitCredentials()).call();
            org.eclipse.jgit.lib.BranchTrackingStatus tracking = org.eclipse.jgit.lib.BranchTrackingStatus.of(repository, branch);
            String trackingName = tracking == null ? null : tracking.getRemoteTrackingBranch();
            ObjectId remote = trackingName == null ? null : repository.resolve(trackingName);
            if (remote == null) {
                return failed(directory, "The remote branch is missing");
            }
            ObjectId local = repository.resolve(Constants.HEAD);
            if (local == null) {
                return failed(directory, "This repository has no commit at HEAD");
            }
            if (local.equals(remote)) {
                if (localCommit != null) {
                    Result pushed = push(git, directory, branch, upstream, Constants.R_HEADS + branch, remote, "Committed local changes", Outcome.SYNCED, localCommit);
                    if (pushed.outcome() != Outcome.SYNCED && pushed.outcome() != Outcome.UP_TO_DATE) {
                        return pushed;
                    }
                }
                return new Result(directory, branch, Outcome.UP_TO_DATE, "Up to date", localCommit, List.of());
            }

            try (RevWalk walk = new RevWalk(repository)) {
                RevCommit localHead = walk.parseCommit(local);
                RevCommit remoteHead = walk.parseCommit(remote);

                // The remote is already contained in the local history: this is a plain push. Without
                // this check a merge commit with an identical tree would be created and recorded as
                // "integrate remote changes" with no changed files.
                if (walk.isMergedInto(remoteHead, localHead)) {
                    return push(git, directory, branch, upstream, Constants.R_HEADS + branch, remote,
                            "Pushed local changes", Outcome.SYNCED, localCommit);
                }

                // The local side is an ancestor of the remote: a fast-forward needs no new commit.
                if (walk.isMergedInto(localHead, remoteHead)) {
                    String blocked = blockedPath(repository, remoteHead.getTree());
                    if (blocked != null) {
                        return failed(directory, "An untracked or ignored file would be overwritten: " + blocked);
                    }
                    updateBranch(repository, branch, local, remote, remoteHead.getTree());
                    return new Result(directory, branch, Outcome.SYNCED, "Fast-forwarded to the remote", localCommit,
                            List.of());
                }

                String message = commitMessage(git, localHead, remoteHead, localCommit);
                Integration integration = integrate(repository, walk, localHead, remoteHead, null);
                if (integration.conflicts().isEmpty()) {
                    ObjectId merged = commit(repository, integration
                            .tree(), local, remote, message == null ? "chore(sync): integrate remote changes" : message);
                    String blocked = blockedPath(repository, integration.tree());
                    if (blocked != null) {
                        return failed(directory, "An untracked or ignored file would be overwritten: " + blocked);
                    }
                    updateBranch(repository, branch, local, merged, integration.tree());
                    String source = Constants.R_HEADS + branch;
                    return push(git, directory, branch, upstream, source, remote, "Integrated remote changes", Outcome.SYNCED, ObjectId
                            .toString(merged));
                }
                if (message == null) {
                    message = "chore(sync): resolve merge conflicts";
                }
                GitSyncPending.save(directory, new Pending(directory.toString(), branch, local.name(), remote.name(), message, integration
                        .conflicts()));
                return new Result(directory, branch, Outcome.CONFLICT, "Choose local or remote for " + integration.conflicts()
                        .size() + " conflicting files", localCommit, integration.conflicts());
            }
        }
    }

    private static String pendingToResume(Path directory, Repository repository, String branch) throws IOException {
        String id = GitSyncPending.get(directory);
        if (id != null && isPendingObsolete(directory, repository, id, branch)) {
            GitSyncPending.clear(directory);
            return null;
        }
        return id;
    }

    static boolean isPendingObsolete(Path directory, Repository repository, String id, String branch) throws IOException {
        if (!GitSyncPending.belongsToBranch(directory, id, branch)) {
            return false;
        }
        var tracking = org.eclipse.jgit.lib.BranchTrackingStatus.of(repository, branch);
        return tracking != null && tracking.getAheadCount() == 0 && tracking.getBehindCount() == 0;
    }

    private static Result resolve(Path directory, String id, Git git, String branch, RemoteBranch upstream)
            throws IOException, GitAPIException {
        Pending pending = GitSyncPending.load(directory, id);
        if (pending == null) {
            GitSyncPending.clear(directory);
            return failed(directory, "The saved conflict decision has expired");
        }
        Repository repository = git.getRepository();
        ObjectId local = ObjectId.fromString(pending.localCommit());
        ObjectId remote = ObjectId.fromString(pending.remoteCommit());
        Map<String, Side> choices = GitSyncPending.choices(directory, id);
        if (choices.size() < pending.conflicts().size() || !Objects.equals(repository.resolve(Constants.HEAD), local)) {
            return new Result(directory, branch, Outcome.CONFLICT, "Choose local or remote for " + pending.conflicts()
                    .size() + " conflicting files", pending.localCommit(), pending.conflicts());
        }
        git.fetch().setRemote(upstream.remote()).setTimeout(60).setCredentialsProvider(new GitCredentials()).call();
        org.eclipse.jgit.lib.BranchTrackingStatus tracking = org.eclipse.jgit.lib.BranchTrackingStatus.of(repository, branch);
        String trackingName = tracking == null ? null : tracking.getRemoteTrackingBranch();
        ObjectId latest = trackingName == null ? null : repository.resolve(trackingName);
        if (latest == null || !latest.equals(remote)) {
            GitSyncPending.clear(directory);
            if (latest == null) {
                return failed(directory, "The remote branch is missing");
            }
            return synchronize(directory, pending.message());
        }
        try (RevWalk walk = new RevWalk(repository)) {
            Integration integration = integrate(repository, walk, walk.parseCommit(local), walk.parseCommit(remote), choices);
            if (!integration.conflicts().isEmpty()) {
                return failed(directory, "Some conflicts could not be applied");
            }
            ObjectId merged = commit(repository, integration.tree(), local, remote, pending.message());
            String blocked = blockedPath(repository, integration.tree());
            if (blocked != null) {
                return failed(directory, "An untracked or ignored file would be overwritten: " + blocked);
            }
            updateBranch(repository, branch, local, merged, integration.tree());
            Result result = push(git, directory, branch, upstream, Constants.R_HEADS + branch, remote, "Resolved merge conflicts", Outcome.SYNCED, ObjectId
                    .toString(merged));
            if (result.outcome() == Outcome.SYNCED || result.outcome() == Outcome.UP_TO_DATE) {
                GitSyncPending.clear(directory);
            } else {
                // The merge is installed locally. Rebase the pending record onto it so a rejected
                // push can be retried without stranding the repository.
                GitSyncPending.save(directory, new Pending(directory.toString(), branch, merged.name(), remote.name(), pending
                        .message(), List.of()));
            }
            return result;
        }
    }

    /** Takes a local commit unless the working tree is clean. */
    private static String snapshot(Git git, String branch, String explicitMessage) throws GitAPIException {
        Status status = git.status().call();
        if (status.isClean()) {
            return null;
        }
        Set<String> changed = new HashSet<>(status.getUncommittedChanges());
        changed.addAll(status.getUntracked());
        git.add().addFilepattern(".").call();
        String message = explicitMessage == null || explicitMessage.isBlank() ? commitMessage(changed) : explicitMessage;
        RevCommit commit = git.commit().setMessage(message).setAllowEmpty(false).call();
        return commit.name();
    }

    /** Generates a Conventional Commit description from the changed paths. */
    static String commitMessage(Collection<String> paths) {
        if (paths.isEmpty()) {
            return "chore(sync): update files";
        }
        List<String> sorted = paths.stream().sorted().toList();
        String name = nameOf(sorted.getFirst());
        if (sorted.size() == 1) {
            return (looksLikeDocumentation(name) ? "docs(sync): update " : "chore(sync): update ") + name;
        }
        return "chore(sync): update " + sorted.size() + " files";
    }

    private static String nameOf(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    private static boolean looksLikeDocumentation(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.equals("readme.md") || lower.equals("changelog.md") || lower.startsWith("readme.") || lower.endsWith(".md") || lower
                .endsWith(".txt");
    }

    /** Describes an integrated remote change when the local side has no new commit. */
    private static String commitMessage(Git git, RevCommit local, RevCommit remote, String localCommit)
            throws GitAPIException, IOException {
        if (localCommit != null) {
            return null;
        }
        List<RevCommit> commits = new ArrayList<>();
        for (RevCommit commit : git.log().addRange(local, remote).call()) {
            commits.add(commit);
        }
        Set<String> paths = changedPaths(git.getRepository(), local.getTree(), remote.getTree());
        if (commits.size() == 1) {
            String description = commits.getFirst().getFullMessage().strip().lines().findFirst().orElse("");
            if (isConventional(description) && description.length() <= 100) {
                return description;
            }
            if (paths.size() == 1) {
                String name = nameOf(paths.iterator().next());
                return (looksLikeDocumentation(name) ? "docs(sync): update " : "chore(sync): update ") + name;
            }
        }
        return "chore(sync): integrate " + commits.size() + " remote commit" + (commits.size() == 1 ? "" : "s");
    }

    private static Set<String> changedPaths(Repository repository, RevTree local, RevTree remote) throws IOException {
        Set<String> paths = new LinkedHashSet<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(local);
            walk.addTree(remote);
            walk.setRecursive(true);
            walk.setFilter(TreeFilter.ANY_DIFF);
            while (walk.next()) {
                paths.add(walk.getPathString());
            }
        }
        return paths;
    }

    private static boolean isConventional(String message) {
        int colon = message.indexOf(':');
        if (colon < 3) {
            return false;
        }
        String type = message.substring(0, colon).replaceAll("\\(.*\\)", "").replace("!", "");
        return Set.of("feat", "fix", "docs", "chore", "style", "refactor", "perf", "test", "build", "ci").contains(type);
    }

    /** A clean merge tree, or the paths that need a side decision. */
    private record Integration(ObjectId tree, List<Conflict> conflicts) {
    }

    private static Integration integrate(Repository repository, RevWalk walk, RevCommit local, RevCommit remote, Map<String, Side> choices)
            throws IOException {
        RevCommit base = mergeBase(repository, local, remote);
        if (base == null && !local.equals(remote)) {
            throw new IOException("The local and remote branches have no common ancestor");
        }
        RevTree baseTree = base == null ? walk.parseTree(local.getTree()) : walk.parseTree(base.getTree());
        CanonicalTreeParser baseParser = parser(walk, baseTree);
        CanonicalTreeParser localParser = parser(walk, walk.parseTree(local.getTree()));
        CanonicalTreeParser remoteParser = parser(walk, walk.parseTree(remote.getTree()));

        List<Conflict> conflicts = new ArrayList<>();
        Map<String, ObjectId> resolved = new LinkedHashMap<>();
        Map<String, FileMode> modes = new LinkedHashMap<>();
        try (org.eclipse.jgit.treewalk.NameConflictTreeWalk tw = new org.eclipse.jgit.treewalk.NameConflictTreeWalk(repository)) {
            tw.addTree(baseParser);
            tw.addTree(localParser);
            tw.addTree(remoteParser);
            tw.setRecursive(false);
            while (tw.next()) {
                String path = tw.getPathString();
                ObjectId b = id(tw, 0);
                ObjectId l = id(tw, 1);
                ObjectId r = id(tw, 2);
                FileMode lb = mode(tw, 0);
                FileMode lm = mode(tw, 1);
                FileMode rm = mode(tw, 2);
                // A folder on one side only is not a collision: the absent side simply lacks the
                // entry. Only a folder facing an existing file needs the user's decision.
                boolean directoryCollision = lm == FileMode.TREE && rm != null && rm != FileMode.TREE
                        || rm == FileMode.TREE && lm != null && lm != FileMode.TREE;
                if (tw.isSubtree()) {
                    if (directoryCollision) {
                        Side choice = choices == null ? null : choices.get(path);
                        if (choice == null) {
                            conflicts.add(new Conflict(path, "", "", true, l != null && lm != FileMode.TREE,
                                    r != null && rm != FileMode.TREE, lm == FileMode.TREE, rm == FileMode.TREE));
                            return new Integration(null, conflicts);
                        }
                        // Commit only the chosen side of a file/directory collision and skip the
                        // other side's subtree entirely.
                        removeSubtree(resolved, path);
                        removeSubtree(modes, path);
                        addSubtree(resolved, modes, repository, choice == Side.LOCAL ? l : r);
                        continue;
                    }
                    tw.enterSubtree();
                    continue;
                }
                if (directoryCollision) {
                    Side choice = choices == null ? null : choices.get(path);
                    if (choice == null) {
                        conflicts.add(new Conflict(path, "", "", true, l != null && lm != FileMode.TREE,
                                r != null && rm != FileMode.TREE, lm == FileMode.TREE, rm == FileMode.TREE));
                        continue;
                    }
                    ObjectId chosen = choice == Side.LOCAL ? l : r;
                    FileMode chosenMode = choice == Side.LOCAL ? lm : rm;
                    if (chosen == null || chosenMode == FileMode.TREE) {
                        removeSubtree(resolved, path);
                        removeSubtree(modes, path);
                    } else {
                        keep(resolved, modes, path, chosen, chosenMode);
                    }
                    continue;
                }
                if (Objects.equals(l, r) && fileModeEquals(lm, rm) || Objects.equals(b, r) && fileModeEquals(lb, rm)) {
                    keep(resolved, modes, path, l, lm);
                    continue;
                }
                if (Objects.equals(lb, l) && fileModeEquals(lb, lm)) {
                    keep(resolved, modes, path, r, rm);
                    continue;
                }
                Side choice = choices == null ? null : choices.get(path);
                if (choice != null) {
                    ObjectId chosen = choice == Side.LOCAL ? l : r;
                    FileMode chosenMode = choice == Side.LOCAL ? lm : rm;
                    if (chosen == null || chosenMode == null || chosenMode == FileMode.TREE) {
                        removeSubtree(resolved, modes, path);
                    } else {
                        keep(resolved, modes, path, chosen, chosenMode);
                    }
                    continue;
                }
                boolean binary = isBinary(repository, b) || isBinary(repository, l) || isBinary(repository, r);
                if (binary || lm == FileMode.TREE || rm == FileMode.TREE || lm != rm || l == null || r == null) {
                    conflicts.add(new Conflict(path, changedLines(repository, b, l), changedLines(repository, b, r),
                            binary, l != null && lm != FileMode.TREE, r != null && rm != FileMode.TREE, lm == FileMode.TREE,
                            rm == FileMode.TREE));
                    continue;
                }
                MergeResult<RawText> merged = new MergeAlgorithm(DiffAlgorithm.getAlgorithm(DiffAlgorithm.SupportedAlgorithm.HISTOGRAM))
                        .merge(RawTextComparator.DEFAULT, text(repository, b), text(repository, l), text(repository, r));
                if (merged.containsConflicts()) {
                    conflicts.add(new Conflict(path, changedLines(repository, b, l), changedLines(repository, b, r),
                            false, true, true, false, false));
                } else {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    new MergeFormatter().formatMerge(out, merged, List.of("BASE", "LOCAL", "REMOTE"), StandardCharsets.UTF_8);
                    ObjectId mergedId;
                    try (ObjectInserter inserter = repository.newObjectInserter()) {
                        mergedId = inserter.insert(Constants.OBJ_BLOB, out.toByteArray());
                        inserter.flush();
                    }
                    keep(resolved, modes, path, mergedId, lm);
                }
            }
        }
        if (!conflicts.isEmpty()) {
            return new Integration(null, conflicts);
        }
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            DirCache cache = DirCache.newInCore();
            DirCacheBuilder builder = cache.builder();
            java.util.NavigableSet<String> paths = new java.util.TreeSet<>();
            for (String path : resolved.keySet()) {
                if (paths.floor(path) != null && path.startsWith(paths.floor(path) + "/")) {
                    continue;
                }
                if (!paths.stream().noneMatch(existing -> path.startsWith(existing + "/"))) {
                    continue;
                }
                paths.add(path);
            }
            resolved.keySet().retainAll(paths);
            modes.keySet().retainAll(paths);
            resolved.entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(entry -> {
                ObjectId value = entry.getValue();
                FileMode mode = modes.get(entry.getKey());
                if (value == null || mode == null || mode == FileMode.TREE) {
                    return;
                }
                DirCacheEntry item = new DirCacheEntry(entry.getKey(), 0);
                item.setObjectId(value);
                item.setFileMode(mode);
                builder.add(item);
            });
            builder.finish();
            ObjectId tree = cache.writeTree(inserter);
            inserter.flush();
            return new Integration(tree, List.of());
        }
    }

    /** Adds every blob below a tree into the merge result. */
    private static void addSubtree(Map<String, ObjectId> resolved, Map<String, FileMode> modes, Repository repository, ObjectId tree)
            throws IOException {
        if (tree == null) {
            return;
        }
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(tree);
            walk.setRecursive(true);
            while (walk.next()) {
                keep(resolved, modes, walk.getPathString(), walk.getObjectId(0), walk.getFileMode(0));
            }
        }
    }

    /** Refuses a checkout that would overwrite an untracked or ignored file with a tracked one. */
    private static String blockedPath(Repository repository, ObjectId tree) throws IOException {
        try (Git git = new Git(repository)) {
            Status status = git.status().call();
            if (status.getUntracked().isEmpty() && status.getIgnoredNotInIndex().isEmpty()) {
                return null;
            }
            boolean ignoreCase = repository.isWorkTreeCaseInsensitive();
            java.util.NavigableSet<String> tracked = new java.util.TreeSet<>();
            try (TreeWalk walk = new TreeWalk(repository)) {
                walk.addTree(tree);
                walk.setRecursive(true);
                while (walk.next()) {
                    tracked.add(key(walk.getPathString(), ignoreCase));
                }
            }
            return java.util.stream.Stream.concat(status.getUntracked().stream(), status.getIgnoredNotInIndex().stream())
                    .filter(path -> overlaps(key(path, ignoreCase), tracked))
                    .findFirst()
                    .orElse(null);
        } catch (GitAPIException error) {
            return message(error);
        }
    }

    private static boolean overlaps(String path, java.util.NavigableSet<String> tracked) {
        String childPrefix = path + "/";
        String child = tracked.ceiling(childPrefix);
        if (tracked.contains(path) || child != null && child.startsWith(childPrefix)) {
            return true;
        }
        for (int slash = path.lastIndexOf('/'); slash >= 0; slash = path.lastIndexOf('/', slash - 1)) {
            if (tracked.contains(path.substring(0, slash))) {
                return true;
            }
        }
        return false;
    }

    private static String key(String path, boolean ignoreCase) {
        return ignoreCase ? path.toLowerCase(java.util.Locale.ROOT) : path;
    }

    private static CanonicalTreeParser parser(RevWalk walk, RevTree tree) throws IOException {
        CanonicalTreeParser parser = new CanonicalTreeParser();
        parser.reset(walk.getObjectReader(), tree);
        return parser;
    }

    private static boolean fileModeEquals(FileMode a, FileMode b) {
        return Objects.equals(a == null ? null : a.getBits(), b == null ? null : b.getBits());
    }

    private static void keep(Map<String, ObjectId> ids, Map<String, FileMode> modes, String path, ObjectId id, FileMode mode) {
        ids.put(path, id);
        modes.put(path, mode);
    }

    private static void removeSubtree(Map<String, ?> paths, String path) {
        paths.keySet().removeIf(entry -> entry.equals(path) || entry.startsWith(path + "/"));
    }

    private static void removeSubtree(Map<String, ObjectId> ids, Map<String, FileMode> modes, String path) {
        removeSubtree(ids, path);
        removeSubtree(modes, path);
    }

    private static ObjectId id(TreeWalk walk, int index) {
        ObjectId id = walk.getObjectId(index);
        return id == null || id.equals(ObjectId.zeroId()) ? null : id;
    }

    private static FileMode mode(TreeWalk walk, int index) {
        FileMode mode = walk.getFileMode(index);
        return mode == FileMode.MISSING || mode == FileMode.TREE && walk.getObjectId(index).equals(ObjectId.zeroId()) ? null : mode;
    }

    /** Uses JGit's merge-base traversal in a dedicated walk so the caller's walk stays reusable. */
    private static RevCommit mergeBase(Repository repository, RevCommit local, RevCommit remote) throws IOException {
        try (RevWalk walk = new RevWalk(repository)) {
            walk.setRetainBody(false);
            walk.setRevFilter(org.eclipse.jgit.revwalk.filter.RevFilter.MERGE_BASE);
            walk.markStart(walk.parseCommit(local));
            walk.markStart(walk.parseCommit(remote));
            return walk.next();
        }
    }

    private static RawText text(Repository repository, ObjectId id) throws IOException {
        return id == null ? RawText.EMPTY_TEXT : new RawText(repository.open(id, Constants.OBJ_BLOB).getBytes());
    }

    private static boolean isBinary(Repository repository, ObjectId id) throws IOException {
        return id != null && RawText.isBinary(repository.open(id, Constants.OBJ_BLOB).getBytes());
    }

    /** Shows only the lines changed on one side, so the UI can display the actual conflict. */
    private static String changedLines(Repository repository, ObjectId base, ObjectId side) throws IOException {
        if (side == null) {
            return "";
        }
        RawText baseText = text(repository, base);
        RawText sideText = text(repository, side);
        org.eclipse.jgit.diff.EditList edits = new org.eclipse.jgit.diff.HistogramDiff()
                .diff(RawTextComparator.DEFAULT, baseText, sideText);
        if (edits.isEmpty()) {
            return "";
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (org.eclipse.jgit.diff.DiffFormatter formatter = new org.eclipse.jgit.diff.DiffFormatter(out)) {
            formatter.setRepository(repository);
            formatter.setContext(2);
            formatter.format(edits, baseText, sideText);
        }
        String diff = out.toString(StandardCharsets.UTF_8);
        String[] lines = diff.split("\\R", -1);
        if (lines.length > 16) {
            diff = String.join("\n", java.util.Arrays.copyOf(lines, 16)) + "\n…";
        }
        return diff.stripTrailing();
    }

    private static ObjectId commit(Repository repository, ObjectId tree, ObjectId local, ObjectId remote, String message)
            throws IOException {
        try (ObjectInserter inserter = repository.newObjectInserter()) {
            CommitBuilder builder = new CommitBuilder();
            builder.setTreeId(tree);
            builder.setParentIds(local, remote);
            String name = repository.getConfig().getString(ConfigConstants.CONFIG_USER_SECTION, null, ConfigConstants.CONFIG_KEY_NAME);
            String email = repository.getConfig().getString(ConfigConstants.CONFIG_USER_SECTION, null, ConfigConstants.CONFIG_KEY_EMAIL);
            PersonIdent author = name == null ? new PersonIdent(repository) : new PersonIdent(name, email == null ? "" : email);
            builder.setAuthor(author);
            builder.setCommitter(author);
            builder.setMessage(message);
            ObjectId id = inserter.insert(builder);
            inserter.flush();
            return id;
        }
    }

    /** Moves the checked-out branch to the integrated commit and checks out its tree. */
    private static void updateBranch(Repository repository, String branch, ObjectId before, ObjectId after, ObjectId tree)
            throws IOException {
        String full = Constants.R_HEADS + branch;
        org.eclipse.jgit.lib.RefUpdate update = repository.updateRef(full);
        update.setExpectedOldObjectId(before);
        update.setNewObjectId(after);
        update.setRefLogMessage("sync: integrate", true);
        if (update.update() != org.eclipse.jgit.lib.RefUpdate.Result.NEW && update
                .getResult() != org.eclipse.jgit.lib.RefUpdate.Result.FORCED && update
                        .getResult() != org.eclipse.jgit.lib.RefUpdate.Result.FAST_FORWARD) {
            throw new IOException("Could not move " + branch + ": " + update.getResult());
        }
        org.eclipse.jgit.dircache.DirCache cache = repository.lockDirCache();
        org.eclipse.jgit.dircache.DirCacheCheckout checkout = new org.eclipse.jgit.dircache.DirCacheCheckout(repository, cache, tree);
        if (!checkout.checkout()) {
            org.eclipse.jgit.lib.RefUpdate rollback = repository.updateRef(full);
            rollback.setExpectedOldObjectId(after);
            rollback.setNewObjectId(before);
            rollback.setForceUpdate(true);
            rollback.setRefLogMessage("sync: rollback", true);
            rollback.update();
            throw new IOException("The integrated files could not be checked out");
        }
    }

    private static Result push(Git git, Path directory, String branch, RemoteBranch upstream, String source, ObjectId expectedRemote, String detail, Outcome outcome, String localCommit)
            throws GitAPIException {
        RefSpec spec = new RefSpec(source + ":" + upstream.ref());
        Iterable<PushResult> responses = git.push()
                .setRemote(upstream.remote())
                .setRefSpecs(spec)
                .setForce(false)
                .setTimeout(60)
                .setCredentialsProvider(new GitCredentials())
                .call();
        String rejection = null;
        for (PushResult response : responses) {
            RemoteRefUpdate update = response.getRemoteUpdate(upstream.ref());
            if (update == null) {
                rejection = "No push result was returned";
                continue;
            }
            if (update.getStatus() != RemoteRefUpdate.Status.OK && update.getStatus() != RemoteRefUpdate.Status.UP_TO_DATE) {
                rejection = update.getMessage() == null ? update.getStatus().name() : update.getMessage();
            }
        }
        if (rejection != null) {
            return new Result(directory, branch, Outcome.FAILED, rejection, localCommit, List.of());
        }
        return new Result(directory, branch, outcome, detail, localCommit, List.of());
    }

    private static String problem(Repository repository) throws IOException {
        RepositoryState state = repository.getRepositoryState();
        if (state != RepositoryState.SAFE) {
            return "Finish the current Git operation (" + state.name() + ") first";
        }
        String branch = repository.getFullBranch();
        if (branch == null || !branch.startsWith(Constants.R_HEADS)) {
            return "Check out a branch before synchronizing";
        }
        return null;
    }

    static String message(Throwable error) {
        String text = error.getMessage();
        return text == null || text.isBlank() ? error.getClass().getSimpleName() : text;
    }

    /** The short name of the checked-out branch, for diagnostics. */
    static String branch(Path directory) throws IOException {
        try (Git git = Git.open(directory.toFile())) {
            return Repository.shortenRefName(git.getRepository().getFullBranch());
        }
    }

    /** The commit at HEAD, for diagnostics. */
    static ObjectId head(Path directory) throws IOException {
        try (Git git = Git.open(directory.toFile())) {
            return git.getRepository().resolve(Constants.HEAD);
        }
    }

    private static Result failed(Path directory, String detail) {
        return new Result(directory, "", Outcome.FAILED, detail, null, List.of());
    }
}
