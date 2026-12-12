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

import java.awt.Image;
import java.awt.Point;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Function;

import javax.swing.JComponent;
import javax.swing.TransferHandler;

import com.formdev.flatlaf.util.UIScale;

import tuatha.de.danaan.file.FileBrowser;
import tuatha.de.danaan.file.FileClipboard;

/**
 * Exports the selected files as an OS file list so they can be dragged into another application,
 * and moves them into a folder when they are dropped back inside Danaan.
 *
 * <p>
 * Only drags started by Danaan can be dropped internally. The marker flavor keeps a drop from a
 * foreign application from moving files the user did not select here.
 */
final class FileDragTransferHandler extends TransferHandler {

    private static final DataFlavor DANAAN_FLAVOR;

    static {
        try {
            DANAAN_FLAVOR = new DataFlavor("application/x-danaan-file-drag;class=java.lang.Boolean");
        } catch (ClassNotFoundException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private final Function<JComponent, List<Path>> selection;

    private final Function<TransferSupport, Path> dropTarget;

    private final BiConsumer<List<Path>, Path> move;

    /** Highlights the tab which would receive the drop; null clears the highlight. */
    private final Consumer<Path> highlight;

    FileDragTransferHandler(Function<JComponent, List<Path>> selection,
            Function<TransferSupport, Path> dropTarget, BiConsumer<List<Path>, Path> move,
            Consumer<Path> highlight) {
        this.selection = selection;
        this.dropTarget = dropTarget;
        this.move = move;
        this.highlight = highlight;
    }

    @Override
    public int getSourceActions(JComponent component) {
        // MOVE is needed for a drop onto a folder inside Danaan; the move itself is performed by
        // FileOperations, so this handler never deletes the source.
        return COPY | MOVE;
    }

    @Override
    protected Transferable createTransferable(JComponent component) {
        List<Path> selected = selection.apply(component);
        List<Path> paths = selected.stream().filter(path -> FileBrowser.archiveLocation(path) == null).toList();
        if (paths.isEmpty()) {
            // Archive entries have no physical path, so they cannot be dragged out; stay silent.
            return null;
        }
        setDragImage(FileDragImage.create(paths));
        setDragImageOffset(new Point(UIScale.scale(16), UIScale.scale(16)));
        return new Payload(paths);
    }

    @Override
    public boolean canImport(TransferSupport support) {
        if (!support.isDrop() || !internal(support)) {
            return false;
        }
        List<Path> sources;
        try {
            sources = FileClipboard.read(support.getTransferable());
        } catch (Exception e) {
            highlight.accept(null);
            return false;
        }
        Path folder = dropTarget.apply(support);
        boolean valid = canMove(sources, folder);
        highlight.accept(valid ? folder : null);
        if (!valid) {
            return false;
        }
        support.setDropAction(MOVE);
        return true;
    }

    @Override
    public boolean importData(TransferSupport support) {
        if (!support.isDrop() || !internal(support)) {
            return false;
        }
        List<Path> sources;
        try {
            sources = FileClipboard.read(support.getTransferable());
        } catch (Exception e) {
            highlight.accept(null);
            return false;
        }
        Path folder = dropTarget.apply(support);
        if (!canMove(sources, folder)) {
            highlight.accept(null);
            return false;
        }
        support.setDropAction(MOVE);
        highlight.accept(null);
        move.accept(sources, folder);
        return true;
    }

    @Override
    protected void exportDone(JComponent source, Transferable data, int action) {
        highlight.accept(null);
    }

    /** Whether this drag was started by Danaan rather than by a foreign application. */
    private static boolean internal(TransferSupport support) {
        return support.getTransferable() instanceof Payload || support.isDataFlavorSupported(DANAAN_FLAVOR);
    }

    /** Whether the sources can be moved into the folder without overwriting a source folder. */
    static boolean canMove(List<Path> sources, Path folder) {
        if (folder == null || sources.isEmpty() || FileBrowser.archiveLocation(folder) != null) {
            return false;
        }
        Path target = folder.toAbsolutePath().normalize();
        if (!Files.isDirectory(target)) {
            return false;
        }
        boolean movable = false;
        for (Path source : sources) {
            if (source == null || FileBrowser.archiveLocation(source) != null) {
                continue;
            }
            Path path = source.toAbsolutePath().normalize();
            Path parent = path.getParent();
            if (parent == null) {
                // A drive root cannot be moved as an item.
                return false;
            }
            if (target.startsWith(path)) {
                // Moving a folder into itself or one of its descendants would lose data.
                return false;
            }
            if (!target.equals(parent)) {
                movable = true;
            }
        }
        return movable;
    }

    private static final class Payload implements Transferable {

        private final List<File> files;

        Payload(List<Path> paths) {
            files = paths.stream().map(Path::toFile).toList();
        }

        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[] {DataFlavor.javaFileListFlavor, DANAAN_FLAVOR};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return DataFlavor.javaFileListFlavor.equals(flavor) || DANAAN_FLAVOR.equals(flavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (DataFlavor.javaFileListFlavor.equals(flavor)) {
                return new ArrayList<>(files);
            }
            if (DANAAN_FLAVOR.equals(flavor)) {
                return Boolean.TRUE;
            }
            throw new UnsupportedFlavorException(flavor);
        }
    }
}
