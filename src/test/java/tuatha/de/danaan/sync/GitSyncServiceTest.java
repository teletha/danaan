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
import org.eclipse.jgit.lib.PersonIdent;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.sync.GitSyncService;

class GitSyncServiceTest {

    private static final PersonIdent AUTHOR = new PersonIdent("Danaan Test", "danaan@example.com");

    @Test
    void discoversDirectRepositoryChildren(@TempDir Path directory) throws Exception {
        Path root = directory.resolve("projects");
        Path repository = root.resolve("repo");
        Files.createDirectories(root);
        Files.createDirectories(root.resolve("plain"));
        try (Git ignored = Git.init().setDirectory(repository.toFile()).call()) {
        }

        assertEquals(List.of(repository.toAbsolutePath().normalize()), GitSyncService.discover(root));
    }

    @Test
    void scanReportsTheCurrentState(@TempDir Path directory) throws Exception {
        Path root = directory.resolve("projects");
        Path repository = root.resolve("repo");
        Files.createDirectories(root);
        try (Git git = Git.init().setDirectory(repository.toFile()).call()) {
            write(git, repository, "tracked.txt", "one", "first");
        }
        Files.writeString(repository.resolve("untracked.txt"), "new");

        var statuses = GitSyncService.scan(root);

        assertEquals(1, statuses.size());
        var status = statuses.getFirst();
        assertFalse(status.branch().isBlank());
        assertFalse(status.clean());
        assertEquals(0, status.modified());
        assertEquals(1, status.untracked());
        assertFalse(status.upstream());
        assertEquals("SAFE", status.state());
        assertNull(status.error());
    }

    private static void write(Git git, Path repository, String name, String content, String message) throws Exception {
        Files.writeString(repository.resolve(name), content);
        git.add().addFilepattern(name).call();
        git.commit().setMessage(message).setAuthor(AUTHOR).setCommitter(AUTHOR).call();
    }
}
