/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.datatransfer.*;
import java.io.File;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.file.FileClipboard;

class FileClipboardTest {
    private Clipboard clipboard() {
        return new Clipboard("test");
    }

    @Test
    void copyRoundTripsImmutableSnapshot() throws Exception {
        Clipboard clipboard = clipboard();
        var source = new java.util.ArrayList<>(List.of(Path.of("one"), Path.of("two")));
        FileClipboard.copy(clipboard, source);
        source.clear();
        assertEquals(List.of(Path.of("one"), Path.of("two")), FileClipboard.read(clipboard));
        assertThrows(UnsupportedOperationException.class, () -> FileClipboard.read(clipboard).add(Path.of("x")));
    }

    @Test
    void foreignFileListIsCopyNotCut() throws Exception {
        Clipboard clipboard = clipboard();
        clipboard.setContents(new Transferable() {
            public DataFlavor[] getTransferDataFlavors() { return new DataFlavor[] { DataFlavor.javaFileListFlavor }; }
            public boolean isDataFlavorSupported(DataFlavor flavor) { return DataFlavor.javaFileListFlavor.equals(flavor); }
            public Object getTransferData(DataFlavor flavor) { return List.of(new File("foreign.txt")); }
        }, null);
        assertFalse(FileClipboard.isCut(clipboard.getContents(null)));
        assertEquals(List.of(Path.of("foreign.txt")), FileClipboard.read(clipboard));
    }

    @Test
    void cutIntentOnlyClearsMatchingClipboardPayload() throws Exception {
        Clipboard clipboard = clipboard();
        Transferable cut = FileClipboard.cut(clipboard, List.of(Path.of("cut.txt")));
        assertTrue(FileClipboard.isCut(cut));
        assertEquals(List.of(Path.of("cut.txt")), FileClipboard.read(cut));
        clipboard.setContents(new StringSelection("newer"), null);
        FileClipboard.clearIfSame(clipboard, cut);
        assertEquals("newer", clipboard.getContents(null).getTransferData(DataFlavor.stringFlavor));

        Transferable current = FileClipboard.cut(clipboard, List.of(Path.of("again.txt")));
        FileClipboard.clearIfSame(clipboard, current);
        assertFalse(FileClipboard.isCut(clipboard.getContents(null)));
    }

    @Test
    void unsupportedTextHasNoFileList() {
        Clipboard clipboard = clipboard();
        clipboard.setContents(new StringSelection("text"), null);
        assertThrows(UnsupportedFlavorException.class, () -> FileClipboard.read(clipboard));
    }
}
