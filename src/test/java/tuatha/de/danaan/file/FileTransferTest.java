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
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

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
