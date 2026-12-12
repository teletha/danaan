/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License").
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.SymbolLookup;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.DosFileAttributeView;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.swing.SwingUtilities;

import laevatain.task.Task;
import laevatain.task.TaskProgress;
import laevatain.task.TaskState;
import laevatain.task.VirtualThreadPool;
import psychopath.Locator;
import tuatha.de.danaan.file.FileOperations;
import tuatha.de.danaan.file.WindowsDirectory;
import tuatha.de.danaan.file.WindowsNative;
import tuatha.de.danaan.file.WindowsOpenWith;
import tuatha.de.danaan.file.FileOperations.DeleteAction;
import tuatha.de.danaan.file.FileOperations.DeleteDecision;

class FileOperationsTest {

    @TempDir
    Path temporary;

    @Test
    void deleteTaskReportsTheFinalFileCount() throws Exception {
        Path first = temporary.resolve("first.txt");
        Path second = temporary.resolve("second.txt");
        Files.writeString(first, "first");
        Files.writeString(second, "second");

        Task<Void> task = new FileOperations().deleteTask(List.of(first, second));
        CountDownLatch done = new CountDownLatch(1);
        task.onDone(finished -> done.countDown());
        VirtualThreadPool.shared().submit(task);

        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertEquals(TaskState.SUCCEEDED, task.state(), () -> String.valueOf(task.error()));
        TaskProgress progress = task.progress();
        assertEquals(progress.total(), progress.done());
        assertEquals("2 / 2", progress.status());
        assertFalse(Files.exists(first));
        assertFalse(Files.exists(second));
    }

    @Test
    void deleteTaskReportsTheFileBeingRemovedAsTheCurrentItem() throws Exception {
        Path first = temporary.resolve("first.txt");
        Path second = temporary.resolve("second.txt");
        Files.writeString(first, "first");
        Files.writeString(second, "second");

        Task<Void> task = new FileOperations().deleteTask(List.of(first, second));
        List<TaskProgress> snapshots = new CopyOnWriteArrayList<>();
        task.onProgress(snapshots::add);
        CountDownLatch done = new CountDownLatch(1);
        task.onDone(finished -> done.countDown());
        VirtualThreadPool.shared().submit(task);

        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertEquals(TaskState.SUCCEEDED, task.state(), () -> String.valueOf(task.error()));
        assertTrue(snapshots.stream().anyMatch(progress -> "first.txt".equals(progress.item())
                || "second.txt".equals(progress.item())), () -> String.valueOf(snapshots));
        assertTrue(snapshots.stream().noneMatch(progress -> progress.status().contains("first.txt")),
                "the file name must stay out of the message");
    }

    @Test
    void retriesEveryReadOnlyGitObjectWhenRequested() throws Exception {
        assumeTrue(WindowsNative.supported());
        Path source = temporary.resolve("repository");
        Path objects = Files.createDirectories(source.resolve(".git/objects/ab"));
        Path first = readOnlyFile(objects.resolve("first"));
        Path second = readOnlyFile(objects.resolve("second"));
        AtomicInteger prompts = new AtomicInteger();
        try {
            Task<Void> task = new FileOperations().deleteTask(List.of(source), (path, error) -> {
                assertTrue(List.of(first, second).contains(path));
                prompts.incrementAndGet();
                return new DeleteDecision(DeleteAction.RETRY, true);
            });
            VirtualThreadPool.shared().submit(task).result().get(10, TimeUnit.SECONDS);
            assertEquals(1, prompts.get());
            assertFalse(Files.exists(source));
        } finally {
            restoreWritable(first);
            restoreWritable(second);
        }
    }

    @Test
    void skipsReadOnlyFilesWithoutRetryingTheirParentDirectories() throws Exception {
        assumeTrue(WindowsNative.supported());
        Path source = temporary.resolve("tree");
        Path nested = Files.createDirectories(source.resolve("nested"));
        Path first = readOnlyFile(nested.resolve("first.txt"));
        Path second = readOnlyFile(source.resolve("second.txt"));
        Path third = Files.writeString(nested.resolve("writable.txt"), "writable");
        AtomicInteger prompts = new AtomicInteger();
        try {
            Task<Void> task = new FileOperations().deleteTask(List.of(source), (path, error) -> {
                assertTrue(List.of(first, second).contains(path), "Skipped entries must not trigger another prompt for their parents");
                prompts.incrementAndGet();
                return new DeleteDecision(DeleteAction.SKIP, true);
            });
            VirtualThreadPool.shared().submit(task).result().get(10, TimeUnit.SECONDS);
            assertEquals(1, prompts.get());
            assertTrue(Files.exists(first));
            assertTrue(Files.exists(second));
            assertFalse(Files.exists(third));
        } finally {
            restoreWritable(first);
            restoreWritable(second);
        }
    }

    @Test
    void stopsBeforeDeletingTheRemainingFiles() throws Exception {
        assumeTrue(WindowsNative.supported());
        Path blocked = readOnlyFile(temporary.resolve("blocked.txt"));
        Path next = Files.writeString(temporary.resolve("next.txt"), "keep");
        try {
            Task<Void> task = new FileOperations().deleteTask(List.of(blocked, next), (path, error) -> {
                assertEquals(blocked, path);
                return new DeleteDecision(DeleteAction.STOP, false);
            });
            VirtualThreadPool.shared().submit(task);
            assertThrows(CancellationException.class, () -> task.result().get(10, TimeUnit.SECONDS));
            assertEquals(TaskState.CANCELLED, task.state());
            assertTrue(Files.exists(blocked));
            assertTrue(Files.exists(next));
        } finally {
            restoreWritable(blocked);
        }
    }

    @Test
    void retriesATrailingSpaceWithoutDeletingTheOrdinarySibling() throws Throwable {
        assumeTrue(WindowsNative.supported());
        Path directory = Files.createTempDirectory(temporary, "exact-delete-");
        Path ordinary = Files.createDirectory(directory.resolve("d"));
        Linker linker = Linker.nativeLinker();
        try (Arena arena = Arena.ofConfined()) {
            SymbolLookup kernel = SymbolLookup.libraryLookup("kernel32.dll", arena);
            var create = linker.downcallHandle(kernel.findOrThrow("CreateDirectoryW"), FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS));
            var remove = linker.downcallHandle(kernel.findOrThrow("RemoveDirectoryW"), FunctionDescriptor.of(JAVA_INT, ADDRESS));
            MemorySegment literal = WindowsNative.wideString(arena, WindowsNative.extendedPath(directory.toString() + "\\d "));
            assertTrue((int) create.invokeExact(literal, MemorySegment.NULL) != 0, "Create the literal directory fixture");
            try {
                Path unusual;
                try (var entries = Files.list(directory)) {
                    unusual = entries.filter(path -> path.getFileName().toString().equals("d ")).findFirst().orElseThrow();
                }
                AtomicInteger prompts = new AtomicInteger();
                Task<Void> task = new FileOperations().deleteTask(List.of(unusual), (path, error) -> {
                    assertEquals(unusual, path);
                    prompts.incrementAndGet();
                    return new DeleteDecision(DeleteAction.RETRY, false);
                });
                VirtualThreadPool.shared().submit(task).result().get(10, TimeUnit.SECONDS);
                assertEquals(1, prompts.get());
                assertTrue(Files.isDirectory(ordinary));
                assertEquals(List.of("d"), WindowsDirectory.list(directory).stream().map(WindowsDirectory.Item::name).toList());
            } finally {
                remove.invoke(literal);
            }
        }
    }

    private static Path readOnlyFile(Path path) throws IOException {
        Files.writeString(path, "read-only");
        Files.getFileAttributeView(path, DosFileAttributeView.class).setReadOnly(true);
        return path;
    }

    private static void restoreWritable(Path path) throws IOException {
        if (Files.exists(path)) {
            Files.getFileAttributeView(path, DosFileAttributeView.class).setReadOnly(false);
        }
    }

    @Test
    void createsNestedDirectoryTrees() throws Exception {
        Path first = temporary.resolve("原稿/初稿");
        Path second = temporary.resolve("原稿/校正");
        Path third = temporary.resolve("画像");
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
        new FileOperations().createDirectories(List.of(first, second, third), failure -> {
            error.set(failure);
            done.countDown();
        });
        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertNull(error.get());
        assertTrue(Files.isDirectory(first));
        assertTrue(Files.isDirectory(second));
        assertTrue(Files.isDirectory(third));
    }

    @Test
    void createsEmptyFilesAndParentDirectories() throws Exception {
        Path first = temporary.resolve("docs/readme.txt");
        Path second = temporary.resolve("images/photo.png");
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
        new FileOperations().createFiles(List.of(first, second), failure -> {
            error.set(failure);
            done.countDown();
        });
        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertNull(error.get());
        assertTrue(Files.isRegularFile(first));
        assertTrue(Files.isRegularFile(second));
        assertEquals(0, Files.size(first));
        assertEquals(0, Files.size(second));
    }

    @Test
    void copiesToExplicitNamesAndPreservesDirectories() throws Exception {
        Path file = Files.writeString(temporary.resolve("report.txt"), "report");
        Path folder = Files.createDirectory(temporary.resolve("photos"));
        Files.createDirectories(folder.resolve("empty/nested"));
        Files.writeString(folder.resolve("note.txt"), "note");
        Path fileCopy = temporary.resolve("report - コピー.txt");
        Path folderCopy = temporary.resolve("photos - コピー");
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
        new FileOperations().copyAs(List.of(file, folder), List.of(fileCopy, folderCopy), false,
                new FileOperations.Listener() {
            @Override
            public void progress(psychopath.Progress progress) {}

            @Override
            public void done(Exception failure) {
                error.set(failure);
                done.countDown();
            }
        });
        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertNull(error.get());
        assertEquals("report", Files.readString(fileCopy));
        assertEquals("note", Files.readString(folderCopy.resolve("note.txt")));
        assertTrue(Files.isDirectory(folderCopy.resolve("empty/nested")));
        assertTrue(Files.exists(file));
        assertTrue(Files.isDirectory(folder));
    }

    @Test
    void copiesEmptyDirectoryAndKeepsSource() throws Exception {
        Path source = Files.createDirectory(temporary.resolve("test"));
        Path target = Files.createDirectory(temporary.resolve("destination"));

        Completion result = transfer(source, target, false);

        assertNull(result.error.get());
        assertEquals(1, result.doneCount.get());
        assertTrue(Files.isDirectory(target.resolve("test")));
        assertTrue(Files.isDirectory(source));
    }

    @Test
    void copiesMultipleEmptyDirectories() throws Exception {
        Path first = Files.createDirectory(temporary.resolve("first"));
        Path second = Files.createDirectory(temporary.resolve("second"));
        Path target = Files.createDirectory(temporary.resolve("destination"));
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
        new FileOperations().copy(List.of(first, second), target, false, new FileOperations.Listener() {
            @Override
            public void progress(psychopath.Progress progress) {}

            @Override
            public void done(Exception failure) {
                error.set(failure);
                done.countDown();
            }
        });
        assertTrue(done.await(10, TimeUnit.SECONDS));
        assertNull(error.get());
        assertTrue(Files.isDirectory(target.resolve("first")));
        assertTrue(Files.isDirectory(target.resolve("second")));
    }

    @Test
    void copiesNestedEmptyDirectoriesAlongsideFiles() throws Exception {
        Path source = Files.createDirectory(temporary.resolve("tree"));
        Files.createDirectories(source.resolve("empty/nested"));
        Files.writeString(source.resolve("note.txt"), "content");
        Path target = Files.createDirectory(temporary.resolve("destination"));

        Completion result = transfer(source, target, false);

        assertNull(result.error.get());
        assertTrue(Files.isDirectory(target.resolve("tree/empty/nested")));
        assertEquals("content", Files.readString(target.resolve("tree/note.txt")));
        assertTrue(Files.isDirectory(source.resolve("empty/nested")));
    }

    @Test
    void movesEmptyDirectory() throws Exception {
        Path source = Files.createDirectory(temporary.resolve("test"));
        Path target = Files.createDirectory(temporary.resolve("destination"));

        Completion result = transfer(source, target, true);

        assertNull(result.error.get());
        assertEquals(1, result.doneCount.get());
        assertTrue(Files.isDirectory(target.resolve("test")));
        assertFalse(Files.exists(source));
    }

    @Test
    void movesNestedEmptyDirectoriesAlongsideFiles() throws Exception {
        Path source = Files.createDirectory(temporary.resolve("tree"));
        Files.createDirectories(source.resolve("empty/nested"));
        Files.writeString(source.resolve("note.txt"), "content");
        Path target = Files.createDirectory(temporary.resolve("destination"));

        Completion result = transfer(source, target, true);

        assertNull(result.error.get());
        assertTrue(Files.isDirectory(target.resolve("tree/empty/nested")));
        assertEquals("content", Files.readString(target.resolve("tree/note.txt")));
        assertFalse(Files.exists(source));
    }

    private Completion transfer(Path source, Path target, boolean move) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
        AtomicInteger doneCount = new AtomicInteger();
        FileOperations.Listener listener = new FileOperations.Listener() {
            @Override
            public void progress(psychopath.Progress progress) {}

            @Override
            public void done(Exception failure) {
                error.set(failure);
                doneCount.incrementAndGet();
                done.countDown();
            }
        };
        FileOperations operations = new FileOperations();
        if (move) {
            operations.move(List.of(source), target, false, listener);
        } else {
            operations.copy(List.of(source), target, false, listener);
        }
        assertTrue(done.await(10, TimeUnit.SECONDS));
        return new Completion(error, doneCount);
    }

    @Test
    void extractsAllSevenZipEntries() throws Exception {
        Path source = temporary.resolve("payload.txt");
        Files.writeString(source, "not an image");
        Path archive = temporary.resolve("bundle.7z");
        Locator.file(source).packTo(Locator.file(archive));

        Path output = temporary.resolve("output");
        Completion completion = extract(archive, output);

        assertNull(completion.error.get());
        assertEquals("not an image", Files.readString(output.resolve("payload.txt")));
    }

    @Test
    void corruptArchiveReportsSingleFailure() throws Exception {
        Path archive = temporary.resolve("broken.7z");
        Files.writeString(archive, "not an archive");
        Completion completion = extract(archive, temporary.resolve("output"));

        assertTrue(completion.error.get() != null);
        assertEquals(1, completion.doneCount.get());
    }

    @Test
    void windowsShellExportsTheOpenWithDialog() {
        assumeTrue(WindowsOpenWith.supported());
        try (Arena arena = Arena.ofConfined()) {
            assertTrue(SymbolLookup.libraryLookup("shell32.dll", arena).find("SHOpenWithDialog").isPresent());
        }
    }

    @Test
    void windowsShellExportsTheElevatedLaunch() {
        assumeTrue(FileOperations.canRunAs(Path.of("app.exe")));
        assertTrue(FileOperations.canRunAs(Path.of("tool.com")));
        assertFalse(FileOperations.canRunAs(Path.of("movie.mp4")));
        assertFalse(FileOperations.canRunAs(Path.of("note.txt")));
        try (Arena arena = Arena.ofConfined()) {
            assertTrue(SymbolLookup.libraryLookup("shell32.dll", arena).find("ShellExecuteW").isPresent());
        }
    }

    @Test
    void materializesMountedEntryByStreamingAndKeepsSuffix() throws Exception {
        Path archive = temporary.resolve("files.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            zip.putNextEntry(new ZipEntry("folder/note.txt"));
            zip.write("mounted content".getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        Path root = Locator.file(archive).asArchiveDirectory().asJavaPath();
        Path materialized = null;
        try {
            Path entry = root.resolve("folder/note.txt");
            materialized = FileOperations.materialize(entry);
            String name = materialized.getFileName().toString();
            assertEquals(".txt", name.substring(name.lastIndexOf('.')));
            assertEquals("mounted content", Files.readString(materialized));
        } finally {
            if (materialized != null) {
                Files.deleteIfExists(materialized);
            }
            root.getFileSystem().close();
        }
    }

    private Completion extract(Path archive, Path output) throws Exception {
        CountDownLatch done = new CountDownLatch(1);
        AtomicReference<Exception> error = new AtomicReference<>();
        AtomicInteger doneCount = new AtomicInteger();
        new FileOperations().extract(archive, output, new FileOperations.Listener() {
            @Override
            public void progress(psychopath.Progress progress) {
            }

            @Override
            public void done(Exception failure) {
                error.set(failure);
                doneCount.incrementAndGet();
                done.countDown();
            }
        });
        assertTrue(done.await(30, TimeUnit.SECONDS));
        SwingUtilities.invokeAndWait(() -> {
        });
        return new Completion(error, doneCount);
    }

    private record Completion(AtomicReference<Exception> error, AtomicInteger doneCount) {
    }
}
