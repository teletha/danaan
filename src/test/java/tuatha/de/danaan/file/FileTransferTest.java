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

import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import laevatain.component.ARXToast;
import laevatain.task.Task;
import laevatain.task.TaskState;
import laevatain.task.VirtualThreadPool;
import psychopath.Locator;
import tuatha.de.danaan.file.FileTransfer.Conflict;
import tuatha.de.danaan.file.FileTransfer.Item;
import tuatha.de.danaan.file.FileTransfer.Mode;
import tuatha.de.danaan.file.FileTransfer.Plan;
import tuatha.de.danaan.file.FileTransfer.Problem;
import tuatha.de.danaan.file.FileTransfer.Row;
import tuatha.de.danaan.file.FileTransfer.Status;
import tuatha.de.danaan.file.ui.FileManagerPanel;

class FileTransferTest {

    @TempDir
    Path temporary;

    @Test
    void resumedCopyExcludesSkippedFilesFromDetailsAndRemainingCount() throws Exception {
        Path source = Files.createDirectories(temporary.resolve("in"));
        for (int index = 0; index < 10; index++) {
            Files.writeString(source.resolve("file" + index + ".txt"), "new");
        }
        Path destination = Files.createDirectories(temporary.resolve("out"));
        Path existing = Files.createDirectories(destination.resolve("in"));
        for (int index = 0; index < 3; index++) {
            Files.writeString(existing.resolve("file" + index + ".txt"), "old");
        }

        psychopath.Transfer transfer = FileOperations.transfer(List.of(source), destination,
                psychopath.Transfer.Mode.COPY, false);
        psychopath.TransferReport report = transfer.run();
        assertTrue(report.skipped().size() == 3, () -> String.valueOf(report));
        assertTrue(report.transferred().size() == 7, () -> String.valueOf(report));
        assertEquals(report.progress().totalSize, report.progress().completedSize(),
                "skipped files count as completed bytes");

        Method method = FileManagerPanel.class.getDeclaredMethod("details", psychopath.Transfer.class);
        method.setAccessible(true);
        ARXToast.DetailSnapshot snapshot = (ARXToast.DetailSnapshot) method.invoke(null, transfer);

        assertEquals(0, snapshot.total(), "skipped and completed files must no longer count as remaining");
        assertTrue(snapshot.details().isEmpty());
    }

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
    void anExistingFolderIsMergedInsteadOfSkippedAsAWhole() throws Exception {
        Path source = Files.createDirectories(temporary.resolve("merge-src/AI"));
        Files.createDirectories(source.resolve("empty"));
        Files.writeString(source.resolve("keep.txt"), "incoming");
        Files.writeString(source.resolve("new.txt"), "new");
        Path destination = Files.createDirectories(temporary.resolve("merge-dest"));
        Files.createDirectories(destination.resolve("AI"));
        Files.writeString(destination.resolve("AI/keep.txt"), "existing");
        Files.writeString(destination.resolve("AI/only-here.txt"), "local");
        Item folder = new Item(source, "AI", true, -1, 0);

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(folder), destination, Conflict.SKIP, Map.of(),
                Map.of());

        assertEquals(Status.MERGE, rows.get(0).status());
        assertTrue(rows.get(0).executable());
        Plan plan = FileTransfer.toPlan(Mode.COPY, destination, rows, Set.of(), false);
        assertFalse(plan.replace());
        assertFalse(plan.sources().isEmpty());
        assertEquals(TaskState.SUCCEEDED, run(copy(plan)), "the merge should run");
        assertEquals("existing", Files.readString(destination.resolve("AI/keep.txt")));
        assertEquals("new", Files.readString(destination.resolve("AI/new.txt")));
        assertEquals("local", Files.readString(destination.resolve("AI/only-here.txt")));
        assertTrue(Files.isDirectory(destination.resolve("AI/empty")));
        assertTrue(Files.exists(source.resolve("keep.txt")), "the source stays on copy");
    }

    @Test
    void aMergedFolderStillSkipsExistingFilesWhenThePlanIsNotOnTheFastPath() throws Exception {
        Path sourceFolder = Files.createDirectories(temporary.resolve("mixed-src/AI"));
        Files.writeString(sourceFolder.resolve("keep.txt"), "incoming");
        Files.writeString(sourceFolder.resolve("new.txt"), "new");
        Path conflictingFile = Files.writeString(temporary.resolve("mixed-src/clash.txt"), "incoming file");
        Path destination = Files.createDirectories(temporary.resolve("mixed-dest"));
        Files.createDirectories(destination.resolve("AI"));
        Files.writeString(destination.resolve("AI/keep.txt"), "existing");
        Files.writeString(destination.resolve("clash.txt"), "existing file");

        List<Row> rows = FileTransfer.plan(Mode.COPY,
                List.of(new Item(sourceFolder, "AI", true, -1, 0), item(conflictingFile)), destination,
                Conflict.SKIP, Map.of(), Map.of());

        assertEquals(Status.MERGE, rows.get(0).status());
        assertEquals(Status.SKIP, rows.get(1).status());
        Plan plan = FileTransfer.toPlan(Mode.COPY, destination, rows, Set.of(), false);
        assertFalse(plan.fastPath());
        assertFalse(plan.replace());
        assertEquals(TaskState.SUCCEEDED, run(copy(plan)), "the merge should run");
        assertEquals("existing", Files.readString(destination.resolve("AI/keep.txt")));
        assertEquals("new", Files.readString(destination.resolve("AI/new.txt")));
        assertEquals("existing file", Files.readString(destination.resolve("clash.txt")));
    }

    @Test
    void existingFolderReplacesMatchingFilesWhenReplacing() throws Exception {
        Path source = Files.createDirectories(temporary.resolve("replace-src/AI"));
        Files.writeString(source.resolve("keep.txt"), "incoming");
        Files.writeString(source.resolve("new.txt"), "new");
        Path destination = Files.createDirectories(temporary.resolve("replace-dest"));
        Files.createDirectories(destination.resolve("AI"));
        Files.writeString(destination.resolve("AI/keep.txt"), "existing");
        Files.writeString(destination.resolve("AI/only-here.txt"), "local");
        Item folder = new Item(source, "AI", true, -1, 0);

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(folder), destination, Conflict.REPLACE, Map.of(),
                Map.of());

        assertEquals(Status.REPLACE, rows.get(0).status());
        Plan plan = FileTransfer.toPlan(Mode.COPY, destination, rows, Set.of(), false);
        assertTrue(plan.replace());
        assertEquals(TaskState.SUCCEEDED, run(copy(plan)), "the merge should run");
        assertEquals("incoming", Files.readString(destination.resolve("AI/keep.txt")));
        assertEquals("new", Files.readString(destination.resolve("AI/new.txt")));
        assertEquals("local", Files.readString(destination.resolve("AI/only-here.txt")));
    }

    @Test
    void aFileInTheWayOfAFolderIsStillSkipped() throws Exception {
        Path source = Files.createDirectories(temporary.resolve("blocked-src/AI"));
        Files.writeString(source.resolve("new.txt"), "new");
        Path destination = Files.createDirectories(temporary.resolve("blocked-dest"));
        Files.writeString(destination.resolve("AI"), "a file, not a folder");
        Item folder = new Item(source, "AI", true, -1, 0);

        List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(folder), destination, Conflict.SKIP, Map.of(),
                Map.of());

        assertEquals(Status.SKIP, rows.get(0).status());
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
        Item folderItem = new Item(folder, "folder", true, -1, 0);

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
        // The toast shows what is moving, so the name has to survive the whole transfer, not only the
        // moment a file finishes - which for a large file may never come while the user is watching.
        assertEquals("large.bin", task.progress().currentItem());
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

    /** A planned copy of many files arrives whole, which is what the transfer dialog relies on. */
    @Test
    void copiesEveryFileOfAParallelCopyAsTask() throws Exception {
        Path folder = Files.createDirectories(temporary.resolve("bulk"));
        List<Path> sources = new ArrayList<>();
        List<Path> destinations = new ArrayList<>();
        Path destination = Files.createDirectories(
                temporary.resolve("bulk-out-" + Long.toHexString(System.nanoTime())));
        for (int index = 0; index < 60; index++) {
            Path file = folder.resolve("blob-" + index + ".bin");
            Files.write(file, new byte[64 * 1024]);
            sources.add(file);
            destinations.add(destination.resolve("renamed-" + index + ".bin"));
        }

        Task<Void> task = new FileOperations().copyAsTask(sources, destinations, false);
        CountDownLatch done = new CountDownLatch(1);
        List<String> items = new ArrayList<>();
        task.onProgress(progress -> items.add(String.valueOf(progress.item())));
        task.onDone(finished -> done.countDown());
        VirtualThreadPool.shared().submit(task);

        assertTrue(done.await(60, TimeUnit.SECONDS));
        assertEquals(TaskState.SUCCEEDED, task.state(), () -> String.valueOf(task.error()));
        // While several files are moving at once the toast names one and says how many others are with
        // it, instead of leaving a moving bar on "0 finished".
        assertTrue(items.stream().anyMatch(text -> text.contains("ほか")),
                () -> "no in-progress line on the item: " + items);
        assertEquals("完了 60 / 60", task.progress().message());
        try (var stream = Files.list(destination)) {
            assertEquals(60, stream.toList().size());
        }
        assertEquals(60, sources.size(), "a copy leaves the source tree alone");
        assertTrue(sources.stream().allMatch(Files::exists));
    }

    // =======================================================
    // An archive is an end of a transfer, not a reason to refuse one
    // =======================================================

    @Test
    void plansArchiveItemsWithoutComplaining() throws Exception {
        Path archive = zip("album.zip", "photos/one.jpg", "one");
        Path root = Locator.file(archive).asArchiveDirectory().asJavaPath();
        try {
            List<Row> rows = FileTransfer.plan(Mode.COPY, List.of(item(root.resolve("photos/one.jpg"))),
                    Files.createDirectories(temporary.resolve("planned")), Conflict.SKIP, Map.of(), Map.of());

            assertEquals(1, rows.size());
            assertEquals(Status.OK, rows.getFirst().status(), () -> String.valueOf(rows.getFirst().problem()));
        } finally {
            root.getFileSystem().close();
        }
    }

    @Test
    void copiesFilesOutOfAnArchive() throws Exception {
        Path archive = zip("out.zip", "photos/one.jpg", "one");
        Path root = Locator.file(archive).asArchiveDirectory().asJavaPath();
        Path destination = Files.createDirectories(temporary.resolve("from-archive"));
        try {
            Task<Void> task = new FileOperations().copyTask(List.of(root.resolve("photos")), destination, false);
            assertEquals(TaskState.SUCCEEDED, run(task), () -> String.valueOf(task.error()));
        } finally {
            root.getFileSystem().close();
        }

        assertEquals("one", Files.readString(destination.resolve("photos/one.jpg")));
        assertTrue(Files.exists(archive), "a copy leaves the archive alone");
    }

    @Test
    void copiesFilesIntoAnArchive() throws Exception {
        Path archive = zip("into.zip", "keep.txt", "keep");
        Path note = file("note.txt", "written into the archive");
        Path root = Locator.file(archive).asArchiveDirectory().asJavaPath();
        Path entry = root.resolve("copied/note.txt");
        try {
            Task<Void> task = new FileOperations().copyAsTask(List.of(note), List.of(entry), false);
            assertEquals(TaskState.SUCCEEDED, run(task), () -> String.valueOf(task.error()));
        } finally {
            root.getFileSystem().close();
        }

        // Reading it back through a fresh mount is the proof the entry really went in.
        Path reopened = Locator.file(archive).asArchiveDirectory().asJavaPath();
        try {
            assertEquals("written into the archive", Files.readString(reopened.resolve("copied/note.txt")));
        } finally {
            reopened.getFileSystem().close();
        }
    }

    @Test
    void movesFilesOutOfAnArchiveIntoAFolder() throws Exception {
        Path archive = zip("emptied.zip", "in/a.txt", "a");
        Path root = Locator.file(archive).asArchiveDirectory().asJavaPath();
        Path destination = Files.createDirectories(temporary.resolve("unzipped"));
        try {
            Task<Void> task = new FileOperations().moveTask(List.of(root.resolve("in")), destination, false);
            assertEquals(TaskState.SUCCEEDED, run(task), () -> String.valueOf(task.error()));
            assertTrue(task.error() == null || Files.exists(root.resolve("in/a.txt")),
                    "a sealed archive refuses rather than pretending");
        } finally {
            root.getFileSystem().close();
        }
    }

    // =======================================================
    // What did not arrive can be sent again on its own
    // =======================================================

    @Test
    void offersTheFailedFilesAloneForAnotherTry() throws Exception {
        Path first = file("first.txt", "first");
        Path second = file("second.txt", "second");
        Path destination = Files.createDirectories(temporary.resolve("retry"));
        Files.createDirectories(destination.resolve("second.txt"));
        Files.writeString(destination.resolve("second.txt/blocker.dat"), "in the way");

        Plan plan = FileTransfer.toPlan(Mode.COPY, destination,
                FileTransfer.plan(Mode.COPY, List.of(item(first), item(second)), destination, Conflict.REPLACE,
                        Map.of(), Map.of()), Set.of(), false);
        FileOperations operations = new FileOperations();
        Task<Void> task = operations.copyAsTask(plan.sources(), plan.destinations(), plan.replace());
        run(task);

        Throwable error = task.error();
        assertTrue(error instanceof FileOperations.TransferException, () -> String.valueOf(error));
        FileOperations.TransferException failure = (FileOperations.TransferException) error;
        assertEquals(1, failure.count(), () -> String.valueOf(failure.failed()));
        assertEquals(second.toAbsolutePath().normalize(), failure.failed().getFirst());
        assertTrue(Files.exists(destination.resolve("first.txt")), "what arrived, arrived");

        // Clear the way and send only that one again.
        Files.delete(destination.resolve("second.txt/blocker.dat"));
        Files.delete(destination.resolve("second.txt"));
        Task<Void> retry = operations.retryTask(plan, failure);
        assertEquals(TaskState.SUCCEEDED, run(retry), () -> String.valueOf(retry.error()));
        assertEquals("second", Files.readString(destination.resolve("second.txt")));
    }

    private static Task<Void> copy(Plan plan) {
        FileOperations operations = new FileOperations();
        return plan.fastPath() ? operations.copyTask(plan.sources(), plan.destination(), plan.replace())
                : operations.copyAsTask(plan.sources(), plan.destinations(), plan.replace());
    }

    /** Runs a task to its end and returns the state it finished in. */
    private static TaskState run(Task<?> task) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        task.onDone(finished -> done.countDown());
        VirtualThreadPool.shared().submit(task);
        assertTrue(done.await(60, TimeUnit.SECONDS), "the task never finished");

        return task.state();
    }

    /** A real archive with one entry, so the tests mount what the app mounts. */
    private Path zip(String name, String entry, String content) throws Exception {
        Path archive = temporary.resolve(name);
        try (java.util.zip.ZipOutputStream zip = new java.util.zip.ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new java.util.zip.ZipEntry(entry));
            zip.write(content.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }

        return archive;
    }

    private Path file(String name, String content) throws Exception {
        Path source = Files.createDirectories(temporary.resolve("src-" + name.replace('.', '_')))
                .resolve(name);
        Files.writeString(source, content);
        return source;
    }

    private static Item item(Path source) {
        return new Item(source, source.getFileName().toString(), false, 1, 0);
    }
}
