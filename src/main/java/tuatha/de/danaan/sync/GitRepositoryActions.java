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

import static org.eclipse.jgit.lib.ConfigConstants.*;

import java.io.IOException;
import java.net.URISyntaxException;
import java.util.List;
import java.util.Locale;
import java.util.NavigableSet;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Stream;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.api.Status;
import org.eclipse.jgit.api.errors.GitAPIException;
import org.eclipse.jgit.dircache.DirCache;
import org.eclipse.jgit.dircache.DirCacheCheckout;
import org.eclipse.jgit.lib.Constants;
import org.eclipse.jgit.lib.ObjectId;
import org.eclipse.jgit.lib.Ref;
import org.eclipse.jgit.lib.Repository;
import org.eclipse.jgit.lib.RepositoryState;
import org.eclipse.jgit.lib.StoredConfig;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.transport.PushResult;
import org.eclipse.jgit.transport.RefSpec;
import org.eclipse.jgit.transport.RemoteConfig;
import org.eclipse.jgit.transport.RemoteRefUpdate;
import org.eclipse.jgit.treewalk.TreeWalk;

import kiss.I;
import tuatha.de.danaan.sync.GitSyncService.Outcome;
import tuatha.de.danaan.sync.GitSyncService.RemoteBranch;
import tuatha.de.danaan.sync.GitSyncService.RepositoryStatus;
import tuatha.de.danaan.sync.GitSyncService.Result;
import tuatha.de.danaan.util.Translations;

/** Manual writes that require a snapshot of the repository shown at confirmation. */
final class GitRepositoryActions {

    record Head(String branch, String commit) {
    }

    private GitRepositoryActions() {
    }

    static Head head(Repository repository) throws IOException {
        Ref head = repository.exactRef(Constants.HEAD);
        String ref = head == null ? "" : head.getLeaf().getName();
        String branch = ref.startsWith(Constants.R_HEADS) ? Repository.shortenRefName(ref) : "";
        ObjectId commit = head == null ? null : head.getObjectId();
        return new Head(branch, commit == null ? null : commit.name());
    }

    static RemoteBranch upstream(Repository repository, String branch) {
        if (branch.isEmpty()) {
            return null;
        }
        StoredConfig config = repository.getConfig();
        String remote = config.getString(CONFIG_BRANCH_SECTION, branch, CONFIG_KEY_REMOTE);
        String merge = config.getString(CONFIG_BRANCH_SECTION, branch, CONFIG_KEY_MERGE);
        if (remote == null || remote.isBlank() || ".".equals(remote) || merge == null
                || !merge.startsWith(Constants.R_HEADS) || !Repository.isValidRefName(merge)) {
            return null;
        }
        return new RemoteBranch(remote, merge);
    }

    static List<String> pushRemotes(Repository repository) {
        return repository.getConfig().getSubsections(CONFIG_REMOTE_SECTION).stream()
                .filter(remote -> canPushTo(repository, remote)).sorted().toList();
    }

    private static boolean canPushTo(Repository repository, String remote) {
        if (remote == null || !repository.getConfig().getSubsections(CONFIG_REMOTE_SECTION).contains(remote)) {
            return false;
        }
        try {
            RemoteConfig config = new RemoteConfig(repository.getConfig(), remote);
            return !config.getPushURIs().isEmpty() || !config.getURIs().isEmpty();
        } catch (URISyntaxException | IllegalArgumentException error) {
            return false;
        }
    }

    static Result push(RepositoryStatus expected, String firstRemote) {
        boolean firstPush = !expected.upstream();
        RemoteBranch target = target(expected, firstRemote);
        try (Git git = Git.open(expected.path().toFile())) {
            Repository repository = git.getRepository();
            String problem = snapshotProblem(repository, expected);
            if (problem != null) {
                return result(expected, Outcome.SKIPPED, problem);
            }
            problem = pushProblem(repository, expected, target);
            if (problem != null) {
                return result(expected, Outcome.SKIPPED, problem);
            }

            // Use the approved commit as the source even if another Git client advances the branch.
            return pushCommit(git, repository, expected, expected.head(), target, firstPush);
        } catch (IOException | GitAPIException | RuntimeException error) {
            return result(expected, Outcome.FAILED, Translations.text("Could not complete the push: {0}", GitSyncService.message(error)));
        }
    }

    static Result commitAndPush(RepositoryStatus expected, String message, String firstRemote) {
        String text = message == null ? "" : message.strip();
        if (text.isEmpty()) {
            return result(expected, Outcome.SKIPPED, Translations.text("Enter a commit message."));
        }
        boolean firstPush = !expected.upstream();
        RemoteBranch target = target(expected, firstRemote);
        try (Git git = Git.open(expected.path().toFile())) {
            Repository repository = git.getRepository();
            String problem = commitSnapshotProblem(repository, expected);
            if (problem != null) {
                return result(expected, Outcome.SKIPPED, problem);
            }
            if (expected.branch().isEmpty()) {
                return result(expected, Outcome.SKIPPED, Translations.text("Check out a branch before committing."));
            }
            problem = pushProblem(repository, expected, target);
            if (problem != null) {
                return result(expected, Outcome.SKIPPED, problem);
            }

            Status status = git.status().call();
            Set<String> tracked = status.getUncommittedChanges();
            Set<String> untracked = status.getUntracked();
            if (tracked.isEmpty() && untracked.isEmpty()) {
                return result(expected, Outcome.UP_TO_DATE, Translations.text("There are no local changes to commit."));
            }
            if (!tracked.equals(expected.changedPaths()) || !untracked.equals(expected.untrackedPaths())) {
                return result(expected, Outcome.SKIPPED,
                        Translations.text("The list of changed files changed. Review it and try again."));
            }

            RevCommit commit;
            try {
                // A single add of "." stages modifications, additions and deletions while
                // respecting ignored files.
                git.add().addFilepattern(".").call();
                commit = git.commit().setMessage(text).setAllowEmpty(false).call();
            } catch (GitAPIException | RuntimeException error) {
                return result(expected, Outcome.FAILED,
                        Translations.text("Could not commit the changes: {0}", GitSyncService.message(error)));
            }

            try {
                Result pushed = pushCommit(git, repository, expected, commit.name(), target, firstPush);
                if (pushed.outcome() == Outcome.FAILED) {
                    return result(expected, Outcome.FAILED,
                            Translations.text("Committed {0}. {1}", shortCommit(commit), pushed.detail()));
                }
                return result(expected, Outcome.PUSHED,
                        Translations.text("Committed {0} and pushed to {1}.", shortCommit(commit), target.displayName()));
            } catch (IOException | GitAPIException | RuntimeException error) {
                return result(expected, Outcome.FAILED, Translations.text("Committed {0}. {1}", shortCommit(commit),
                        Translations.text("Could not complete the push: {0}", GitSyncService.message(error))));
            }
        } catch (IOException | GitAPIException | RuntimeException error) {
            return result(expected, Outcome.FAILED,
                    Translations.text("Could not commit the changes: {0}", GitSyncService.message(error)));
        }
    }

    private static RemoteBranch target(RepositoryStatus expected, String firstRemote) {
        return expected.upstream() ? expected.remoteBranch()
                : new RemoteBranch(firstRemote, Constants.R_HEADS + expected.branch());
    }

    private static String pushProblem(Repository repository, RepositoryStatus expected, RemoteBranch target)
            throws IOException {
        if (expected.branch().isEmpty()) {
            return Translations.text("Check out a branch before pushing.");
        }
        if (!Objects.equals(expected.remoteBranch(), upstream(repository, expected.branch()))) {
            return Translations.text("The upstream changed. Review the current status and try again.");
        }
        if (target.remote() == null || target.remote().isBlank() || !canPushTo(repository, target.remote())) {
            return Translations.text("Configure a remote before pushing.");
        }
        return null;
    }

    private static Result pushCommit(Git git, Repository repository, RepositoryStatus expected, String commit,
            RemoteBranch target, boolean firstPush) throws IOException, GitAPIException {
        RefSpec spec = new RefSpec(commit + ":" + target.ref());
        Iterable<PushResult> responses = git.push().setRemote(target.remote()).setRefSpecs(spec).setForce(false)
                .setTimeout(60).setCredentialsProvider(new GitCredentials()).call();
        return pushResult(repository, expected, target, responses, firstPush);
    }

    private static String shortCommit(RevCommit commit) {
        return commit.name().substring(0, 7);
    }

    private static Result pushResult(Repository repository, RepositoryStatus expected, RemoteBranch target,
            Iterable<PushResult> responses, boolean firstPush) {
        boolean updated = false;
        int accepted = 0;
        String rejection = null;
        for (PushResult response : responses) {
            RemoteRefUpdate update = response.getRemoteUpdate(target.ref());
            if (update == null) {
                rejection = Translations.text("The remote did not report a result for the branch.");
                continue;
            }
            switch (update.getStatus()) {
            case OK -> {
                updated = true;
                accepted++;
            }
            case UP_TO_DATE -> accepted++;
            case REJECTED_NONFASTFORWARD, REJECTED_REMOTE_CHANGED ->
                rejection = Translations.text("The remote branch has changes. The push was rejected.");
            default -> rejection = update.getMessage() == null ? update.getStatus().name() : update.getMessage();
            }
        }
        String destination = target.displayName();
        if (rejection != null || accepted == 0) {
            String reason = rejection == null ? Translations.text("No push result was returned.") : rejection;
            String detail = accepted == 0 ? Translations.text("Push to {0} failed: {1}", destination, reason)
                    : Translations.text("Push to {0} succeeded at some destinations only: {1}", destination, reason);
            return result(expected, Outcome.FAILED, detail);
        }
        if (firstPush) {
            RemoteBranch current = upstream(repository, expected.branch());
            if (current != null && !current.equals(target)) {
                return result(expected, Outcome.FAILED,
                        Translations.text("Push to {0} was accepted, but the upstream was changed elsewhere.", destination));
            }
            try {
                if (current == null) {
                    StoredConfig config = repository.getConfig();
                    config.setString(CONFIG_BRANCH_SECTION, expected.branch(), CONFIG_KEY_REMOTE, target.remote());
                    config.setString(CONFIG_BRANCH_SECTION, expected.branch(), CONFIG_KEY_MERGE, target.ref());
                    config.save();
                }
            } catch (IOException error) {
                return result(expected, Outcome.FAILED, Translations.text("Push to {0} was accepted, but the upstream could not be saved: {1}",
                        destination, GitSyncService.message(error)));
            }
        }
        String detail = firstPush ? Translations.text("Upstream set to {0}.", destination) : destination;
        return result(expected, updated ? Outcome.PUSHED : Outcome.UP_TO_DATE, detail);
    }

    static Result restoreHead(RepositoryStatus expected) {
        try (Git git = Git.open(expected.path().toFile())) {
            Repository repository = git.getRepository();
            DirCache index = repository.lockDirCache();
            try {
                String problem = snapshotProblem(repository, expected);
                if (problem != null) {
                    return result(expected, Outcome.SKIPPED, problem);
                }
                Status status = git.status().call();
                var changes = status.getUncommittedChanges();
                if (changes.isEmpty()) {
                    return result(expected, Outcome.UP_TO_DATE, Translations.text("There are no tracked changes to restore."));
                }
                if (!changes.equals(expected.changedPaths())) {
                    return result(expected, Outcome.SKIPPED, Translations.text("The list of changed files changed. Review it and try again."));
                }
                ObjectId tree = repository.resolve(expected.head() + "^{tree}");
                String blocked = blockedPath(repository, tree, status);
                if (blocked != null) {
                    return result(expected, Outcome.SKIPPED,
                            Translations.text("An untracked or ignored path would be overwritten: {0}", blocked));
                }

                // Check out the tree into the index and working tree without updating HEAD or a ref.
                DirCacheCheckout checkout = new DirCacheCheckout(repository, index, tree);
                if (!checkout.checkout() || !git.status().call().getUncommittedChanges().isEmpty()) {
                    return result(expected, Outcome.FAILED, Translations.text("Some tracked changes could not be restored."));
                }
                return result(expected, Outcome.RESTORED, Translations.text("Tracked files restored to HEAD."));
            } finally {
                index.unlock();
            }
        } catch (IOException | GitAPIException | RuntimeException error) {
            return result(expected, Outcome.FAILED,
                    Translations.text("Could not restore to HEAD: {0}", GitSyncService.message(error)));
        }
    }

    private static String snapshotProblem(Repository repository, RepositoryStatus expected) throws IOException {
        RepositoryState state = repository.getRepositoryState();
        if (state != RepositoryState.SAFE) {
            return Translations.text("Finish the current Git operation ({0}) first.", state.name());
        }
        Head current = head(repository);
        if (current.commit() == null) {
            return Translations.text("This repository has no commit at HEAD.");
        }
        if (!current.commit().equals(expected.head()) || !current.branch().equals(expected.branch())) {
            return Translations.text("HEAD changed. Review the current status and try again.");
        }
        return null;
    }

    /** A commit may start an unborn branch, so unlike the other writes it accepts a null HEAD. */
    private static String commitSnapshotProblem(Repository repository, RepositoryStatus expected) throws IOException {
        RepositoryState state = repository.getRepositoryState();
        if (state != RepositoryState.SAFE) {
            return Translations.text("Finish the current Git operation ({0}) first.", state.name());
        }
        Head current = head(repository);
        if (!current.branch().equals(expected.branch()) || !Objects.equals(current.commit(), expected.head())) {
            return Translations.text("HEAD changed. Review the current status and try again.");
        }
        return null;
    }

    private static String blockedPath(Repository repository, ObjectId tree, Status status) throws IOException {
        if (status.getUntracked().isEmpty() && status.getIgnoredNotInIndex().isEmpty()) {
            return null;
        }
        // JGit can overwrite ignored entries during checkout. Protect file and directory collisions in both directions.
        boolean ignoreCase = repository.isWorkTreeCaseInsensitive();
        NavigableSet<String> tracked = new TreeSet<>();
        try (TreeWalk walk = new TreeWalk(repository)) {
            walk.addTree(tree);
            walk.setRecursive(true);
            while (walk.next()) {
                tracked.add(pathKey(walk.getPathString(), ignoreCase));
            }
        }
        return Stream.concat(status.getUntracked().stream(), status.getIgnoredNotInIndex().stream())
                .filter(path -> overlaps(pathKey(path, ignoreCase), tracked)).findFirst().orElse(null);
    }

    private static boolean overlaps(String path, NavigableSet<String> tracked) {
        String childPrefix = path + "/";
        String child = tracked.ceiling(childPrefix);
        if (tracked.contains(path) || (child != null && child.startsWith(childPrefix))) {
            return true;
        }
        for (int slash = path.lastIndexOf('/'); slash >= 0; slash = path.lastIndexOf('/', slash - 1)) {
            if (tracked.contains(path.substring(0, slash))) {
                return true;
            }
        }
        return false;
    }

    private static String pathKey(String path, boolean ignoreCase) {
        return ignoreCase ? path.toLowerCase(Locale.ROOT) : path;
    }

    private static Result result(RepositoryStatus expected, Outcome outcome, String detail) {
        return new Result(expected.path(), expected.branch(), outcome, 0, detail, java.util.List.of());
    }
}
