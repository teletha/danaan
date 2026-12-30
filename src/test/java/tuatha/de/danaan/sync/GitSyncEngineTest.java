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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.eclipse.jgit.api.Git;
import org.eclipse.jgit.lib.ConfigConstants;
import org.eclipse.jgit.revwalk.RevCommit;
import org.eclipse.jgit.transport.URIish;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.sync.GitSyncEngine;
import tuatha.de.danaan.sync.GitSyncPending;
import tuatha.de.danaan.sync.GitSyncEngine.Outcome;
import tuatha.de.danaan.sync.GitSyncEngine.Result;
import tuatha.de.danaan.sync.GitSyncEngine.Side;

class GitSyncEngineTest {

    @Test
    void commitsLocalChangesWithConventionalMessage() {
        assertEquals("docs(sync): update README.md", GitSyncEngine.commitMessage(List.of("README.md")));
        assertEquals("chore(sync): update 2 files", GitSyncEngine.commitMessage(List.of("a.txt", "b.txt")));
    }

    @Test
    void synchronizesBothSidesBeyondFastForward(@TempDir Path directory) throws Exception {
        Path workspace = Files.createTempDirectory(directory, "run-");
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        setup(bare, local, "base\n");
        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        commitAndPush(second, "remote.txt", "remote\n", "docs: add remote note");
        commit(local, "local2.txt", "new local\n", "docs: add local note");

        Result result = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.SYNCED, result.outcome(), result.detail());
        assertTrue(Files.exists(local.resolve("shared.txt")));
        assertTrue(Files.exists(local.resolve("local2.txt")));
        assertTrue(Files.exists(local.resolve("remote.txt")));
        try (Git git = Git.open(local.toFile())) {
            assertTrue(git.status().call().isClean());
        }
    }

    @Test
    void asksForSideChoiceOnTextConflictAndFinishesAfterChoose(@TempDir Path directory) throws Exception {
        Path workspace = Files.createTempDirectory(directory, "run-");
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        setup(bare, local, "one\ntwo\nthree\n");

        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        commitAndPush(second, "shared.txt", "one\nremote\ntwo\nthree\n", "docs: remote edit");
        try (Git ignored = Git.open(local.toFile())) {
            Files.writeString(local.resolve("shared.txt"), "one\nlocal\ntwo\nthree\n");
        }

        Result conflict = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.CONFLICT, conflict.outcome(), conflict.detail());
        assertEquals(1, conflict.conflicts().size());
        assertEquals("shared.txt", conflict.conflicts().getFirst().path());
        assertTrue(conflict.conflicts().getFirst().local().contains("+local"),
                conflict.conflicts().getFirst().local());
        assertTrue(conflict.conflicts().getFirst().remote().contains("+remote"),
                conflict.conflicts().getFirst().remote());
        assertTrue(Files.readString(local.resolve("shared.txt")).contains("local"));

        GitSyncPending.choose(local, "shared.txt", Side.REMOTE);
        Result resolved = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.SYNCED, resolved.outcome(), resolved.detail());
        String content = Files.readString(local.resolve("shared.txt"));
        assertTrue(content.contains("remote"), content);
        assertTrue(!content.contains("<<<<<<<"), content);
        try (Git git = Git.open(local.toFile())) {
            assertTrue(git.status().call().isClean());
        }
    }

    @Test
    void persistsConflictPreviewsAndChoicesAcrossRestart(@TempDir Path directory) throws Exception {
        Path workspace = Files.createTempDirectory(directory, "run-");
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        setup(bare, local, "one\ntwo\nthree\n");

        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        commitAndPush(second, "shared.txt", "one\nremote\ntwo\nthree\n", "docs: remote edit");
        try (Git ignored = Git.open(local.toFile())) {
            Files.writeString(local.resolve("shared.txt"), "one\nlocal\ntwo\nthree\n");
        }

        assertEquals(Outcome.CONFLICT, GitSyncEngine.synchronize(local).outcome());
        String id = GitSyncPending.get(local);
        var pending = GitSyncPending.load(local, id);
        assertEquals("shared.txt", pending.conflicts().getFirst().path());
        assertTrue(pending.conflicts().getFirst().local().contains("+local"));
        assertTrue(pending.conflicts().getFirst().remote().contains("+remote"));
        GitSyncPending.choose(local, "shared.txt", Side.LOCAL);
        assertEquals(Side.LOCAL, GitSyncPending.choices(local, id).get("shared.txt"));
        assertEquals(Outcome.SYNCED, GitSyncEngine.synchronize(local).outcome());
        assertTrue(Files.readString(local.resolve("shared.txt")).contains("local"));
    }

    @Test
    void ignoresSavedConflictAfterBothBranchesReachTheSameCommit(@TempDir Path directory) throws Exception {
        Path bare = directory.resolve("bare.git");
        Path local = directory.resolve("local");
        setup(bare, local, "one\ntwo\nthree\n");

        Path second = directory.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        commitAndPush(second, "shared.txt", "one\nremote\ntwo\nthree\n", "docs: remote edit");
        commit(local, "shared.txt", "one\nlocal\ntwo\nthree\n", "docs: local edit");

        assertEquals(Outcome.CONFLICT, GitSyncEngine.synchronize(local).outcome());
        var pending = GitSyncPending.load(local, GitSyncPending.get(local));
        assertTrue(GitSyncService.scan(local, null).getFirst().needsDecision());
        assertTrue(GitSyncService.hasPendingDecisions(local.toString()));
        Result waiting = GitSyncEngine.pull(local);
        assertTrue(waiting.detail().contains("decision is waiting"), waiting.detail());

        GitSyncPending.choose(local, "shared.txt", Side.REMOTE);
        assertEquals(Outcome.SYNCED, GitSyncEngine.synchronize(local).outcome());
        GitSyncPending.save(local, pending);

        assertFalse(GitSyncService.scan(local, null).getFirst().needsDecision());
        assertFalse(GitSyncService.hasPendingDecisions(local.toString()));
        Result updated = GitSyncEngine.pull(local);
        assertEquals(Outcome.UP_TO_DATE, updated.outcome(), updated.detail());
        assertNull(GitSyncPending.get(local));

        GitSyncPending.save(local, pending);
        assertEquals(Outcome.UP_TO_DATE, GitSyncEngine.synchronize(local).outcome());
        assertNull(GitSyncPending.get(local));
    }

    @Test
    void refusesOverwritingAnIgnoredFileWithARemoteAddition(@TempDir Path directory) throws Exception {
        Path workspace = Files.createTempDirectory(directory, "run-");
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        setup(bare, local, "base\n");

        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        commitAndPush(second, "private.txt", "remote\n", "docs: add file");
        Files.createDirectories(local.resolve(".git/info"));
        Files.writeString(local.resolve("private.txt"), "local private\n");
        Files.writeString(local.resolve(".git/info/exclude"), "private.txt\n");

        Result result = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.FAILED, result.outcome());
        assertEquals("local private\n", Files.readString(local.resolve("private.txt")));
    }

    @Test
    void surfacesFileDirectoryCollisionAsAConflict(@TempDir Path directory) throws Exception {
        Path workspace = Files.createTempDirectory(directory, "run-");
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        setup(bare, local, "base\n");

        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        try (Git git = Git.open(second.toFile())) {
            Files.createDirectories(second.resolve("item"));
            Files.writeString(second.resolve("item/nested.txt"), "remote\n");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("docs: add directory").call();
            git.push().call();
        }
        try (Git git = Git.open(local.toFile())) {
            Files.writeString(local.resolve("item"), "local file\n");
            git.add().addFilepattern(".").call();
            git.commit().setMessage("docs: add file").call();
        }

        Result conflict = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.CONFLICT, conflict.outcome(), conflict.detail());
        assertEquals("item", conflict.conflicts().getFirst().path());
        GitSyncPending.choose(local, "item", Side.LOCAL);
        var pending = GitSyncPending.load(local, GitSyncPending.get(local));
        assertEquals(Side.LOCAL, GitSyncPending.choices(local, GitSyncPending.get(local)).get("item"));
    }

    @Test
    void acceptsADirectoryAddedOnOneSideOnly(@TempDir Path directory) throws Exception {
        Path workspace = Files.createTempDirectory(directory, "run-");
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        setup(bare, local, "base\n");

        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        commitAndPush(second, "remote.txt", "remote\n", "chore: remote change");

        Path added = local.resolve("src/added/nested.txt");
        Files.createDirectories(added.getParent());
        Files.writeString(added, "local\n");
        try (Git git = Git.open(local.toFile())) {
            git.add().addFilepattern(".").call();
            git.commit().setMessage("docs: add directory").call();
        }

        Result result = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.SYNCED, result.outcome(), result.detail());
        assertEquals("local\n", Files.readString(added));
        assertEquals("remote\n", Files.readString(local.resolve("remote.txt")));
    }

    @Test
    void pushesLocalCommitsWithoutCreatingAMergeCommit(@TempDir Path directory) throws Exception {
        Path workspace = Files.createTempDirectory(directory, "run-");
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        setup(bare, local, "base\n");

        commit(local, "local.txt", "local\n", "chore: local change");

        Result result = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.SYNCED, result.outcome(), result.detail());
        try (Git git = Git.open(local.toFile())) {
            RevCommit head = git.log().setMaxCount(1).call().iterator().next();
            assertEquals(1, head.getParentCount(), "the remote had no new commit, so no merge is needed");
        }
        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        assertEquals("local\n", Files.readString(second.resolve("local.txt")));
    }

    @Test
    void fastForwardsWhenTheLocalSideHasNoChanges(@TempDir Path directory) throws Exception {
        Path workspace = Files.createTempDirectory(directory, "run-");
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        setup(bare, local, "base\n");

        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        commitAndPush(second, "remote.txt", "remote\n", "chore: remote change");

        Result result = GitSyncEngine.synchronize(local);

        assertEquals(Outcome.SYNCED, result.outcome(), result.detail());
        assertEquals("remote\n", Files.readString(local.resolve("remote.txt")));
        try (Git git = Git.open(local.toFile())) {
            RevCommit head = git.log().setMaxCount(1).call().iterator().next();
            assertEquals(1, head.getParentCount(), "a fast-forward must not add a merge commit");
            assertEquals("chore: remote change", head.getShortMessage());
        }
    }

    @Test
    void pullsRemoteChangesWithoutCommittingOrPushingLocalWork(@TempDir Path directory) throws Exception {
        Path workspace = Files.createTempDirectory(directory, "run-");
        Path bare = workspace.resolve("bare.git");
        Path local = workspace.resolve("local");
        setup(bare, local, "base\n");

        Path second = workspace.resolve("second");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(second.toFile()).call()) {
        }
        commitAndPush(second, "remote.txt", "remote\n", "chore: remote change");
        commit(local, "local.txt", "local\n", "chore: local change");
        Files.writeString(local.resolve("draft.txt"), "uncommitted\n");

        Result result = GitSyncEngine.pull(local);

        assertEquals(Outcome.SYNCED, result.outcome(), result.detail());
        assertEquals("remote\n", Files.readString(local.resolve("remote.txt")));
        assertEquals("local\n", Files.readString(local.resolve("local.txt")));
        assertEquals("uncommitted\n", Files.readString(local.resolve("draft.txt")));
        try (Git git = Git.open(local.toFile())) {
            assertTrue(git.status().call().getUntracked().contains("draft.txt"),
                    "pull must not commit the working tree");
        }

        Path third = workspace.resolve("third");
        try (Git ignored = Git.cloneRepository().setURI(bare.toUri().toString()).setDirectory(third.toFile()).call()) {
        }
        assertTrue(Files.exists(third.resolve("remote.txt")));
        assertFalse(Files.exists(third.resolve("draft.txt")), "pull must not push local work");
    }

    /** Sets up a bare remote and its initial local checkout. */
    private static void setup(Path bare, Path local, String content) throws Exception {
        try (Git ignored = Git.init().setBare(true).setDirectory(bare.toFile()).call()) {
        }
        try (Git git = Git.init().setDirectory(local.toFile()).call()) {
            Files.writeString(local.resolve("shared.txt"), content);
            git.add().addFilepattern(".").call();
            git.commit().setMessage("chore: initial").call();
            String branch = git.getRepository().getBranch();
            git.remoteAdd().setName("origin").setUri(new URIish(bare.toUri().toString())).call();
            git.push().setRemote("origin").setRefSpecs(new org.eclipse.jgit.transport.RefSpec(
                    "refs/heads/" + branch + ":refs/heads/" + branch)).call();
            upstream(git, branch);
        }
    }

    private static void commit(Path directory, String name, String content, String message) throws Exception {
        try (Git git = Git.open(directory.toFile())) {
            Files.writeString(directory.resolve(name), content);
            git.add().addFilepattern(".").call();
            git.commit().setMessage(message).call();
        }
    }

    private static void commitAndPush(Path directory, String name, String content, String message) throws Exception {
        try (Git git = Git.open(directory.toFile())) {
            Files.writeString(directory.resolve(name), content);
            git.add().addFilepattern(".").call();
            git.commit().setMessage(message).call();
            git.push().call();
        }
    }

    private static void upstream(Git git, String branch) {
        var config = git.getRepository().getConfig();
        config.setString(ConfigConstants.CONFIG_BRANCH_SECTION, branch, ConfigConstants.CONFIG_KEY_REMOTE, "origin");
        config.setString(ConfigConstants.CONFIG_BRANCH_SECTION, branch, ConfigConstants.CONFIG_KEY_MERGE,
                "refs/heads/" + branch);
        try {
            config.save();
        } catch (Exception error) {
            throw new RuntimeException(error);
        }
    }
}
