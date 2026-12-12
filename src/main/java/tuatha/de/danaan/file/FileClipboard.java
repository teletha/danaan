/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import java.awt.datatransfer.Clipboard;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.Transferable;
import java.awt.datatransfer.UnsupportedFlavorException;
import java.io.IOException;
import java.io.File;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** OS file-list clipboard bridge, compatible with Explorer. */
public final class FileClipboard {
    private static final DataFlavor CUT_FLAVOR;
    static {
        try { CUT_FLAVOR = new DataFlavor("application/x-danaan-file-cut;class=java.lang.Boolean"); }
        catch (ClassNotFoundException e) { throw new ExceptionInInitializerError(e); }
    }
    private static final class Payload implements Transferable {
        final List<File> files;
        final boolean cut;
        Payload(List<Path> paths, boolean cut) { this.files = paths.stream().map(Path::toFile).toList(); this.cut = cut; }
        @Override public DataFlavor[] getTransferDataFlavors() {
            return cut ? new DataFlavor[] { DataFlavor.javaFileListFlavor, CUT_FLAVOR } : new DataFlavor[] { DataFlavor.javaFileListFlavor };
        }
        @Override public boolean isDataFlavorSupported(DataFlavor flavor) {
            return DataFlavor.javaFileListFlavor.equals(flavor) || cut && CUT_FLAVOR.equals(flavor);
        }
        @Override public Object getTransferData(DataFlavor flavor) throws UnsupportedFlavorException {
            if (DataFlavor.javaFileListFlavor.equals(flavor)) return new ArrayList<>(files);
            if (cut && CUT_FLAVOR.equals(flavor)) return Boolean.TRUE;
            throw new UnsupportedFlavorException(flavor);
        }
    }
    private FileClipboard() {}

    public static void copy(Clipboard clipboard, List<Path> paths) {
        clipboard.setContents(new Payload(paths, false), null);
    }

    public static Transferable cut(Clipboard clipboard, List<Path> paths) {
        Payload payload = new Payload(paths, true);
        clipboard.setContents(payload, null);
        return payload;
    }
    public static boolean isCut(Transferable value) { return value != null && value.isDataFlavorSupported(CUT_FLAVOR); }
    public static void clearIfSame(Clipboard clipboard, Transferable value) {
        if (value != null && clipboard.getContents(null) == value) {
            clipboard.setContents(new Payload(List.of(), false), null);
        }
    }
    public static List<Path> read(Transferable contents) throws IOException, UnsupportedFlavorException {
        if (contents == null || !contents.isDataFlavorSupported(DataFlavor.javaFileListFlavor))
            throw new UnsupportedFlavorException(DataFlavor.javaFileListFlavor);
        Object value = contents.getTransferData(DataFlavor.javaFileListFlavor);
        if (!(value instanceof List<?> list)) throw new UnsupportedFlavorException(DataFlavor.javaFileListFlavor);
        List<Path> paths = new ArrayList<>();
        for (Object item : list) {
            if (!(item instanceof File file)) throw new UnsupportedFlavorException(DataFlavor.javaFileListFlavor);
            paths.add(file.toPath());
        }
        return List.copyOf(paths);
    }

    public static List<Path> read(Clipboard clipboard) throws IOException, UnsupportedFlavorException {
        return read(clipboard.getContents(null));
    }
}
