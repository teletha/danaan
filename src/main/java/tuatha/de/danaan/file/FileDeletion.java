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

import static java.nio.file.FileVisitResult.CONTINUE;
import static java.nio.file.FileVisitResult.SKIP_SUBTREE;
import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

import java.io.IOException;
import java.nio.file.AccessDeniedException;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.nio.file.attribute.DosFileAttributeView;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CancellationException;

import kiss.I;
import laevatain.task.TaskContext;
import tuatha.de.danaan.file.FileOperations.DeleteAction;
import tuatha.de.danaan.file.FileOperations.DeleteDecision;
import tuatha.de.danaan.file.FileOperations.DeleteFailureHandler;
import tuatha.de.danaan.util.Translations;

/** A single delete job, including decisions for entries the filesystem could not delete. */
final class FileDeletion extends SimpleFileVisitor<Path> {

    private final TaskContext context;
    private final DeleteFailureHandler failures;
    private final Set<Path> keptDirectories = new HashSet<>();
    private DeleteAction remembered;
    private long total;
    private long processed;
    private long skipped;

    FileDeletion(TaskContext context, DeleteFailureHandler failures) {
        this.context = context;
        this.failures = failures;
    }

    void delete(List<Path> roots) throws IOException {
        countEntries(roots);
        context.progress(0, total, "0 / " + total);
        for (Path root : roots) {
            context.checkCancelled();
            keptDirectories.clear();
            Files.walkFileTree(root, this);
        }
        context.checkCancelled();
        String counts = processed + " / " + processed;
        if (skipped > 0) {
            counts += " · " + Translations.text("{0} skipped", skipped);
        }
        context.progress(processed, processed, counts);
    }

    private void countEntries(List<Path> roots) throws IOException {
        SimpleFileVisitor<Path> counter = new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) {
                count();
                return attributes.isOther() || WindowsExactDeletion.required(dir) ? SKIP_SUBTREE : CONTINUE;
            }

            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                return count();
            }

            @Override
            public FileVisitResult visitFileFailed(Path path, IOException error) {
                // Defer the decision to the deletion pass.
                return count();
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException error) {
                context.checkCancelled();
                return CONTINUE;
            }

            private FileVisitResult count() {
                context.checkCancelled();
                total++;
                return CONTINUE;
            }
        };
        for (Path root : roots) {
            context.checkCancelled();
            Files.walkFileTree(root, counter);
        }
    }

    @Override
    public FileVisitResult preVisitDirectory(Path dir, BasicFileAttributes attributes) throws IOException {
        context.checkCancelled();
        if (attributes.isOther() || WindowsExactDeletion.required(dir)) {
            // Treat junctions as leaves and let the literal-path retry open unusual directories.
            process(dir);
            return SKIP_SUBTREE;
        }
        return CONTINUE;
    }

    @Override
    public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
        return process(file);
    }

    @Override
    public FileVisitResult visitFileFailed(Path path, IOException error) throws IOException {
        return process(path);
    }

    @Override
    public FileVisitResult postVisitDirectory(Path dir, IOException error) throws IOException {
        return process(dir);
    }

    private FileVisitResult process(Path path) throws IOException {
        context.checkCancelled();
        Path name = path.getFileName();
        context.item(name == null ? path.toString() : name.toString());
        if (keptDirectories.remove(path) || !remove(path)) {
            // A skipped entry retains its containing directories without further prompts.
            if (path.getParent() != null) {
                keptDirectories.add(path.getParent());
            }
        }
        processed++;
        long expected = Math.max(processed, total);
        context.progress(processed, expected, processed + " / " + expected);
        return CONTINUE;
    }

    private boolean remove(Path path) throws IOException {
        boolean exactPath = WindowsExactDeletion.required(path);
        IOException failure;
        if (exactPath) {
            // A normal Windows delete can silently resolve to a similarly named entry.
            failure = new FileSystemException(path.toString(), null,
                    Translations.text("This path contains a name ending in a space or a period."));
        } else {
            try {
                Files.deleteIfExists(path);
                return true;
            } catch (IOException error) {
                failure = error;
            }
        }
        DeleteAction action = remembered;
        while (true) {
            context.checkCancelled();
            if (action == null) {
                DeleteDecision decision = failures.resolve(path, failure);
                action = decision.action();
                if (decision.applyToRemaining()) {
                    remembered = action;
                }
            }
            context.checkCancelled();
            switch (action) {
                case STOP -> throw new CancellationException();
                case SKIP -> {
                    skipped++;
                    return false;
                }
                case RETRY -> {
                    try {
                        if (exactPath) {
                            WindowsExactDeletion.delete(path, context);
                        } else {
                            retry(path);
                        }
                        return true;
                    } catch (NoSuchFileException gone) {
                        return true;
                    } catch (IOException error) {
                        // Even a remembered retry must let the user decide if it still fails.
                        failure = error;
                        action = null;
                    }
                }
            }
        }
    }

    private static void retry(Path path) throws IOException {
        try {
            Files.deleteIfExists(path);
        } catch (AccessDeniedException denied) {
            DosFileAttributeView dos = Files.getFileAttributeView(path, DosFileAttributeView.class, NOFOLLOW_LINKS);
            if (!WindowsNative.supported() || dos == null) {
                throw denied;
            }
            var attributes = dos.readAttributes();
            if (!attributes.isRegularFile() || !attributes.isReadOnly()) {
                throw denied;
            }
            dos.setReadOnly(false);
            try {
                Files.deleteIfExists(path);
            } catch (IOException error) {
                try {
                    dos.setReadOnly(true);
                } catch (IOException restoreError) {
                    error.addSuppressed(restoreError);
                }
                throw error;
            }
        }
    }
}
