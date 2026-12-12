/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.TransferHandler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.file.FileBrowser;
import tuatha.de.danaan.file.ui.FileDragTransferHandler;

class FileDragTransferHandlerTest {

    private static final DataFlavor INTERNAL = flavor("application/x-danaan-file-drag;class=java.lang.Boolean");

    @TempDir
    Path folder;

    @Test
    void exportsSelectedPathsAsAnOsFileList() throws Exception {
        JComponent source = new JPanel();
        FileDragTransferHandler handler = handler(component -> List.of(Path.of("one.txt"), Path.of("folder")));

        Transferable payload = handler.createTransferable(source);

        assertNotNull(payload);
        assertTrue(payload.isDataFlavorSupported(DataFlavor.javaFileListFlavor));
        assertTrue(payload.isDataFlavorSupported(INTERNAL));
        assertEquals(List.of(new File("one.txt"), new File("folder")),
                payload.getTransferData(DataFlavor.javaFileListFlavor));
        // A folder inside Danaan moves the files; another application must not delete them.
        assertEquals(TransferHandler.COPY | TransferHandler.MOVE, handler.getSourceActions(source));
    }

    @Test
    void emptySelectionDoesNotStartADrag() {
        FileDragTransferHandler handler = new FileDragTransferHandler(component -> List.of(),
                support -> null, (sources, target) -> {
                }, folder -> {
                });

        assertNull(handler.createTransferable(new JPanel()));
    }

    @Test
    void archiveEntriesAreNotExported() throws Exception {
        Path zip = folder.resolve("album.zip");
        try (ZipOutputStream output = new ZipOutputStream(Files.newOutputStream(zip))) {
            output.putNextEntry(new ZipEntry("notes.txt"));
            output.write("notes".getBytes(StandardCharsets.UTF_8));
        }
        Path real = Files.writeString(folder.resolve("real.txt"), "real");
        Path entry = list(new FileBrowser(), zip).getFirst().path();
        try (var mount = entry.getFileSystem()) {
            assertNotNull(FileBrowser.archiveLocation(entry));
            assertFalse(FileDragTransferHandler.canMove(List.of(real), entry.getParent()),
                    "files cannot be moved into a mounted archive");
            FileDragTransferHandler handler = new FileDragTransferHandler(
                    component -> List.of(entry, real), support -> null,
                    (sources, target) -> {
                    }, folder -> {
                    });

            Transferable payload = handler.createTransferable(new JPanel());

            assertNotNull(payload);
            assertEquals(List.of(real.toFile()), payload.getTransferData(DataFlavor.javaFileListFlavor));

            FileDragTransferHandler onlyArchive = new FileDragTransferHandler(
                    component -> List.of(entry), support -> null,
                    (sources, target) -> {
                    }, folder -> {
                    });
            assertNull(onlyArchive.createTransferable(new JPanel()));
        }
    }

    @Test
    void movesOnlyIntoAnotherFolder() throws Exception {
        Path source = Files.writeString(folder.resolve("source.txt"), "source");
        Path destination = Files.createDirectory(folder.resolve("destination"));

        assertTrue(FileDragTransferHandler.canMove(List.of(source), destination));
        assertFalse(FileDragTransferHandler.canMove(List.of(source), folder),
                "dropping into the current folder is a no-op");
    }

    @Test
    void refusesToMoveAFolderIntoItselfOrItsChild() throws Exception {
        Path parent = Files.createDirectory(folder.resolve("parent"));
        Files.createDirectory(parent.resolve("child"));

        assertFalse(FileDragTransferHandler.canMove(List.of(parent), parent));
        assertFalse(FileDragTransferHandler.canMove(List.of(parent), parent.resolve("child")));
    }

    @Test
    void refusesNonFoldersAndDriveRoots() throws Exception {
        Path source = Files.writeString(folder.resolve("source.txt"), "source");
        Path file = Files.writeString(folder.resolve("file.txt"), "file");

        assertFalse(FileDragTransferHandler.canMove(List.of(source), file));
        assertFalse(FileDragTransferHandler.canMove(List.of(source), null));
        assertFalse(FileDragTransferHandler.canMove(List.of(folder.getRoot()), folder));
    }

    private static FileDragTransferHandler handler(Function<JComponent, List<Path>> selection) {
        return new FileDragTransferHandler(selection, support -> null, (sources, target) -> {
        }, folder -> {
        });
    }

    private static DataFlavor flavor(String definition) {
        try {
            return new DataFlavor(definition);
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
    }

    private static List<FileBrowser.Entry> list(FileBrowser browser, Path path) throws Exception {
        CompletableFuture<List<FileBrowser.Entry>> result = new CompletableFuture<>();
        browser.list(path, (entries, error) -> {
            if (error == null) {
                result.complete(entries);
            } else {
                result.completeExceptionally(error);
            }
        });
        return result.get(10, TimeUnit.SECONDS);
    }
}
