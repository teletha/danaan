/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.ui;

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
import java.util.function.Supplier;

import javax.swing.JComponent;
import javax.swing.TransferHandler;

import com.formdev.flatlaf.util.UIScale;

import tuatha.de.danaan.file.ui.FileDragImage;
import tuatha.de.danaan.media.Photo;

/**
 * Exports the selected library photos as an OS file list, so they can be dropped on another
 * application. Archive entries have no physical file to hand over and are left out; a drag which
 * only contains virtual entries never starts.
 */
final class PhotoDragTransferHandler extends TransferHandler {

    private final Supplier<List<Photo>> selection;

    PhotoDragTransferHandler(Supplier<List<Photo>> selection) {
        this.selection = selection;
    }

    @Override
    public int getSourceActions(JComponent component) {
        // Dragging a photo out never moves or deletes it.
        return COPY;
    }

    @Override
    protected Transferable createTransferable(JComponent component) {
        List<Path> paths = selection.get().stream()
                .filter(photo -> !photo.archived())
                .map(photo -> photo.path().toAbsolutePath().normalize())
                .filter(Files::isRegularFile)
                .toList();
        if (paths.isEmpty()) {
            return null;
        }
        Image preview = FileDragImage.create(paths);
        if (preview != null) {
            setDragImage(preview);
            setDragImageOffset(new Point(UIScale.scale(16), UIScale.scale(16)));
        }
        return new Payload(paths);
    }

    /** A file list, the flavor every desktop application understands. */
    private static final class Payload implements Transferable {

        private final List<File> files;

        Payload(List<Path> paths) {
            files = paths.stream().map(Path::toFile).toList();
        }

        @Override
        public DataFlavor[] getTransferDataFlavors() {
            return new DataFlavor[] {DataFlavor.javaFileListFlavor};
        }

        @Override
        public boolean isDataFlavorSupported(DataFlavor flavor) {
            return DataFlavor.javaFileListFlavor.equals(flavor);
        }

        @Override
        public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (DataFlavor.javaFileListFlavor.equals(flavor)) {
                return new ArrayList<>(files);
            }
            throw new UnsupportedFlavorException(flavor);
        }
    }
}
