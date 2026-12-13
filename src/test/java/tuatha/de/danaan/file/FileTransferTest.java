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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import laevatain.task.Task;
import laevatain.task.TaskState;
import laevatain.task.VirtualThreadPool;
import tuatha.de.danaan.file.FileTransfer.Conflict;
import tuatha.de.danaan.file.FileTransfer.Item;
import tuatha.de.danaan.file.FileTransfer.Mode;
import tuatha.de.danaan.file.FileTransfer.Plan;
import tuatha.de.danaan.file.FileTransfer.Problem;
import tuatha.de.danaan.file.FileTransfer.Row;
import tuatha.de.danaan.file.FileTransfer.Status;

class FileTransferTest {

    @TempDir
    Path temporary;

    @Test
    void plansOkWithoutCollision() throws Exception {
        Path source = file("a.txt", "a");
        Path destination = Files.createDirectories(temporary.resolve("dest"));

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(item(source)), destination, Conflict.SKIP, Map.of(),
                Map.of());

        assertEquals(1, rows.size());
        assertEquals(Status.OK, rows.get(0).status());
        assertEquals(destination.resolve("a.txt"), rows.get(0).destination());
    }

    @Test
    void skipsCollisionsByDefault() throws Exception {
        Path source = file("a.txt", "a");
        Path destination = Files.createDirectories(temporary.resolve("dest"));
        Files.writeString(destination.resolve("a.txt"), "existing");

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(item(source)), destination, Conflict.SKIP, Map.of(),
                Map.of());

        assertEquals(Status.SKIP, rows.get(0).status());
        assertEquals(Conflict.SKIP, rows.get(0).conflict());
        assertFalse(rows.get(0).executable());
    }

    @Test
    void suggestsUniqueNamesForRenameResolution() throws Exception {
        Path source = file("a.txt", "a");
        Path destination = Files.createDirectories(temporary.resolve("dest"));
        Files.writeString(destination.resolve("a.txt"), "existing");
        Files.writeString(destination.resolve("a - コピー.txt"), "existing copy");

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(item(source)), destination, Conflict.RENAME, Map.of(),
                Map.of());

        assertEquals(Status.RENAME, rows.get(0).status());
        assertEquals("a - コピー (2).txt", rows.get(0).destinationName());
    }

    @Test
    void moveRenameSuggestionUsesNumberedSuffix() throws Exception {
        Path source = file("b.txt", "b");
        Path destination = Files.createDirectories(temporary.resolve("dest"));
        Files.writeString(destination.resolve("b.txt"), "existing");

        List<Row> rows = FileTransfer.plan(Mode.MOVE, List.of(item(source)), destination, Conflict.RENAME, Map.of(),
                Map.of());

        assertEquals("b (2).txt", rows.get(0).destinationName());
    }

    @Test
    void customNameIsPlannedAsRename() throws Exception {
        Path source = file("a.txt", "a");
        Path destination = Files.createDirectories(temporary.resolve("dest"));

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(item(source)), destination, Conflict.SKIP, Map.of(),
                Map.of(source, "renamed.txt"));

        assertEquals(Status.RENAME, rows.get(0).status());
        assertEquals(destination.resolve("renamed.txt"), rows.get(0).destination());
    }

    @Test
    void perItemOverrideWinsOverDefaultPolicy() throws Exception {
        Path source = file("a.txt", "a");
        Path destination = Files.createDirectories(temporary.resolve("dest"));
        Files.writeString(destination.resolve("a.txt"), "existing");

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(item(source)), destination, Conflict.SKIP,
                Map.of(source, Conflict.REPLACE), Map.of());

        assertEquals(Status.REPLACE, rows.get(0).status());
    }

    @Test
    void duplicateCustomNamesAreRejected() throws Exception {
        Path first = file("a.txt", "a");
        Path second = file("b.txt", "b");
        Path destination = Files.createDirectories(temporary.resolve("dest"));

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(item(first), item(second)), destination,
                Conflict.REPLACE, Map.of(), Map.of(first, "same.txt", second, "same.txt"));

        assertEquals(Status.RENAME, rows.get(0).status());
        assertEquals(Status.ERROR, rows.get(1).status());
        assertEquals(Problem.DUPLICATE_NAME, rows.get(1).problem());
    }

    @Test
    void moveIntoOwnFolderAndSubtreeAreErrors() throws Exception {
        Path folder = Files.createDirectories(temporary.resolve("folder"));
        Files.writeString(folder.resolve("inner.txt"), "inner");
        Item folderItem = new Item(folder, "folder", true, -1);

        List<Row> sameFolder = FileTransfer.plan(Mode.MOVE, List.of(folderItem), temporary, Conflict.SKIP, Map.of(),
                Map.of());
        assertEquals(Problem.SAME_FOLDER, sameFolder.get(0).problem());

        List<Row> subtree = FileTransfer.plan(Mode.MOVE, List.of(folderItem), folder, Conflict.SKIP, Map.of(),
                Map.of());
        assertEquals(Problem.INTO_SUBTREE, subtree.get(0).problem());

        List<Row> copyIntoItself = FileTransfer.plan(Mode.COPY, List.of(folderItem), folder, Conflict.SKIP,
                Map.of(), Map.of());
        assertEquals(Problem.INTO_SUBTREE, copyIntoItself.get(0).problem());
    }

    @Test
    void invalidDestinationMarksEveryRow() throws Exception {
        Path source = file("a.txt", "a");
        Path destinationAsFile = Files.writeString(temporary.resolve("dest-file"), "not a folder");

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(item(source)), destinationAsFile, Conflict.SKIP,
                Map.of(), Map.of());

        assertEquals(Status.ERROR, rows.get(0).status());
        assertEquals(Problem.INVALID_DESTINATION, rows.get(0).problem());
    }

    @Test
    void missingDestinationIsPlannedAsCreation() throws Exception {
        Path source = file("a.txt", "a");
        Path destination = temporary.resolve("new/nested");

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(item(source)), destination, Conflict.SKIP, Map.of(),
                Map.of());

        assertEquals(Status.OK, rows.get(0).status());
        assertEquals(destination.resolve("a.txt"), rows.get(0).destination());
    }

    @Test
    void fastPathAppliesToUniformReplace() throws Exception {
        Path source = file("a.txt", "a");
        Path destination = Files.createDirectories(temporary.resolve("dest"));
        Files.writeString(destination.resolve("a.txt"), "existing");

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(item(source)), destination, Conflict.REPLACE, Map.of(),
                Map.of());
        Plan plan = FileTransfer.toPlan(Mode.COPY, destination, rows, Set.of(), false);

        assertTrue(plan.fastPath());
        assertTrue(plan.replace());
        assertEquals(List.of(source), plan.sources());
        assertEquals(List.of(destination.resolve("a.txt")), plan.destinations());
    }

    @Test
    void fastPathRejectedForMixedResolutionsRenamesAndExclusions() throws Exception {
        Path first = file("a.txt", "a");
        Path second = file("b.txt", "b");
        Path destination = Files.createDirectories(temporary.resolve("dest"));
        Files.writeString(destination.resolve("a.txt"), "existing");
        Files.writeString(destination.resolve("b.txt"), "existing");
        List<Item> items = List.of(item(first), item(second));

        List<Row> mixed = FileTransfer.plan(Mode.COPY, items, destination, Conflict.SKIP,
                Map.of(first, Conflict.REPLACE), Map.of());
        assertFalse(FileTransfer.toPlan(Mode.COPY, destination, mixed, Set.of(), false).fastPath());

        List<Row> renamed = FileTransfer.plan(Mode.COPY, items, destination, Conflict.RENAME, Map.of(), Map.of());
        assertFalse(FileTransfer.toPlan(Mode.COPY, destination, renamed, Set.of(), false).fastPath());

        List<Row> uniform = FileTransfer.plan(Mode.COPY, items, destination, Conflict.REPLACE, Map.of(), Map.of());
        assertFalse(FileTransfer.toPlan(Mode.COPY, destination, uniform, Set.of(first), false).fastPath());
    }

    @Test
    void moveAsTaskMovesTreesToExplicitDestinations() throws Exception {
        Path sourceDirectory = Files.createDirectories(temporary.resolve("project"));
        Files.createDirectories(sourceDirectory.resolve("empty"));
        Files.writeString(sourceDirectory.resolve("note.txt"), "note");
        Path sourceFile = file("single.txt", "single");
        // The destination and its parent do not exist yet: the move creates them.
        Path destination = temporary.resolve("created/target");

        Task<Void> task = new FileOperations().moveAsTask(List.of(sourceDirectory, sourceFile),
                List.of(destination.resolve("renamed-project"), destination.resolve("single.txt")), false);
        CountDownLatch done = new CountDownLatch(1);
        task.onDone(finished -> done.countDown());
        VirtualThreadPool.shared().submit(task);

        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertEquals(TaskState.SUCCEEDED, task.state(), () -> String.valueOf(task.error()));
        assertFalse(Files.exists(sourceDirectory));
        assertFalse(Files.exists(sourceFile));
        assertEquals("note", Files.readString(destination.resolve("renamed-project/note.txt")));
        assertTrue(Files.isDirectory(destination.resolve("renamed-project/empty")));
        assertEquals("single", Files.readString(destination.resolve("single.txt")));
    }

    @Test
    void copyAsTaskReportsByteProgressToCompletion() throws Exception {
        byte[] content = new byte[4 * 1024 * 1024];
        for (int index = 0; index < content.length; index++) {
            content[index] = (byte) index;
        }
        Path source = file("large.bin", "");
        Files.write(source, content);
        Path destination = temporary.resolve("copied.bin");
        // JUnit 6 caches @TempDir values, so a previous run's output may still sit here.
        Files.deleteIfExists(destination);

        Task<Void> task = new FileOperations().copyAsTask(List.of(source), List.of(destination), false);
        CountDownLatch done = new CountDownLatch(1);
        task.onDone(finished -> done.countDown());
        VirtualThreadPool.shared().submit(task);

        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertEquals(TaskState.SUCCEEDED, task.state(), () -> String.valueOf(task.error()));
        assertEquals(content.length, task.progress().done());
        assertEquals(content.length, task.progress().total());
        assertEquals(-1, Files.mismatch(source, destination));
    }

    @Test
    void copiesManyFilesAndPreservesEmptyDirectories() throws Exception {
        Path folder = Files.createDirectories(temporary.resolve("folder"));
        Files.createDirectories(folder.resolve("empty/nested"));
        Files.writeString(folder.resolve("a.txt"), "a");
        for (int index = 0; index < 40; index++) {
            Files.writeString(folder.resolve("file-" + index + ".txt"), "content-" + index);
        }
        // JUnit 6 caches @TempDir values, so the destination gets a unique name per run.
        Path destination = Files.createDirectories(temporary.resolve("out-" + Long.toHexString(System.nanoTime())));

        Task<Void> task = new FileOperations().copyTask(List.of(folder), destination, false);
        CountDownLatch done = new CountDownLatch(1);
        task.onDone(finished -> done.countDown());
        VirtualThreadPool.shared().submit(task);

        assertTrue(done.await(20, TimeUnit.SECONDS));
        assertEquals(TaskState.SUCCEEDED, task.state(), () -> String.valueOf(task.error()));
        Path copied = destination.resolve("folder");
        try (var walked = Files.walk(copied)) {
            List<String> seen = walked.filter(Files::isRegularFile).map(path -> path.getFileName().toString()).sorted()
                    .toList();
            assertEquals(41, seen.size(), "copied files: " + seen);
        }
        assertEquals("content-39", Files.readString(copied.resolve("file-39.txt")));
        assertTrue(Files.isDirectory(copied.resolve("empty/nested")), "empty directories survive");
        assertTrue(Files.isDirectory(folder.resolve("empty/nested")), "the source keeps its tree on copy");
        assertEquals(task.progress().total(), task.progress().done());
    }

    @Test
    void movesTreesAcrossExplicitDestinationsAndRemovesSourceDirectories() throws Exception {
        Path folder = Files.createDirectories(temporary.resolve("payload"));
        Files.createDirectories(folder.resolve("deep/empty"));
        Files.writeString(folder.resolve("deep/keep.txt"), "keep");
        Path destination = Files.createDirectories(
                temporary.resolve("drop-" + Long.toHexString(System.nanoTime())));

        Task<Void> task = new FileOperations().moveTask(List.of(folder), destination, false);
        CountDownLatch done = new CountDownLatch(1);
        task.onDone(finished -> done.countDown());
        VirtualThreadPool.shared().submit(task);

        assertTrue(done.await(20, TimeUnit.SECONDS));
        assertEquals(TaskState.SUCCEEDED, task.state(), () -> String.valueOf(task.error()));
        assertFalse(Files.exists(folder), "the moved tree is gone");
        assertEquals("keep", Files.readString(destination.resolve("payload/deep/keep.txt")));
        assertTrue(Files.isDirectory(destination.resolve("payload/deep/empty")));
    }

    @Test
    void skipsExistingDestinationsWithoutFailingTheJob() throws Exception {
        Path folder = Files.createDirectories(temporary.resolve("sources"));
        Files.writeString(folder.resolve("new.txt"), "new");
        Files.writeString(folder.resolve("clash.txt"), "incoming");
        Path destination = Files.createDirectories(
                temporary.resolve("existing-" + Long.toHexString(System.nanoTime())));
        Files.writeString(destination.resolve("clash.txt"), "kept");

        Task<Void> task = new FileOperations().copyTask(List.of(folder.resolve("new.txt"),
                folder.resolve("clash.txt")), destination, false);
        CountDownLatch done = new CountDownLatch(1);
        task.onDone(finished -> done.countDown());
        VirtualThreadPool.shared().submit(task);

        assertTrue(done.await(20, TimeUnit.SECONDS));
        assertEquals(TaskState.SUCCEEDED, task.state(), () -> String.valueOf(task.error()));
        assertEquals("new", Files.readString(destination.resolve("new.txt")));
        assertEquals("kept", Files.readString(destination.resolve("clash.txt")), "skip keeps the original");
    }

    @Test
    void reportsProgressForEveryFileOfAParallelCopy() throws Exception {
        Path folder = Files.createDirectories(temporary.resolve("bulk"));
        long sum = 0;
        for (int index = 0; index < 60; index++) {
            byte[] content = new byte[64 * 1024];
            Files.write(folder.resolve("blob-" + index + ".bin"), content);
            sum += content.length;
        }
        final long bytes = sum;
        Path destination = Files.createDirectories(
                temporary.resolve("bulk-out-" + Long.toHexString(System.nanoTime())));
        List<TransferEngine.Root> roots = new ArrayList<>();
        try (var stream = Files.list(folder)) {
            stream.forEach(file -> roots.add(new TransferEngine.Root(file, destination.resolve(file.getFileName()))));
        }

        AtomicLong transferred = new AtomicLong();
        AtomicInteger completed = new AtomicInteger();
        TransferEngine.run(roots, TransferEngine.Action.COPY, false, false, new TransferEngine.ProgressSink() {
            @Override
            public void planned(long totalBytes, int totalFiles) {
                assertEquals(bytes, totalBytes);
                assertEquals(60, totalFiles);
            }

            @Override
            public void transferred(long count) {
                transferred.addAndGet(count);
            }

            @Override
            public void itemStarted(String item) {
            }

            @Override
            public void fileDone(String item) {
                completed.incrementAndGet();
            }
        }, () -> {
        });

        assertEquals(60, completed.get());
        assertEquals(bytes, transferred.get());
        try (var stream = Files.list(destination)) {
            assertEquals(60, stream.toList().size());
        }
    }

    private Path file(String name, String content) throws Exception {
        Path source = Files.createDirectories(temporary.resolve("src-" + name.replace('.', '_')))
                .resolve(name);
        Files.writeString(source, content);
        return source;
    }

    private static Item item(Path source) {
        return new Item(source, source.getFileName().toString(), false, 1);
    }
}
