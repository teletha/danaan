/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal;

import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BOOLEAN;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.Linker;
import java.lang.foreign.MemoryLayout;
import java.lang.foreign.SymbolLookup;
import java.lang.invoke.MethodHandle;
import java.nio.file.Path;

/** The libghostty-vt 1.0.2 C ABI on 64-bit Windows. size_t and intptr_t are 64-bit. */
final class GhosttyBindings {

    /** Shared layout of GhosttyTerminalScrollViewport and GhosttyPoint: tag and aligned 16-byte union. */
    static final MemoryLayout TAGGED_COORDINATE_LAYOUT = MemoryLayout.structLayout(JAVA_INT,
            MemoryLayout.paddingLayout(4), MemoryLayout.sequenceLayout(2, JAVA_LONG));

    /** GhosttyGridRef: page pointer, column and row within the page. */
    static final MemoryLayout GRID_REF_LAYOUT = MemoryLayout.structLayout(ADDRESS, JAVA_SHORT, JAVA_SHORT,
            MemoryLayout.paddingLayout(4));

    static final FunctionDescriptor WRITE_PTY_CALLBACK = FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS, JAVA_LONG);

    static final FunctionDescriptor DESKTOP_NOTIFICATION_CALLBACK = FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, ADDRESS);

    static final FunctionDescriptor COLOR_SCHEME_CALLBACK = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS, ADDRESS, ADDRESS);

    static final Linker LINKER = Linker.nativeLinker();

    private static final FunctionDescriptor CREATE = FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS);
    private static final FunctionDescriptor FREE = FunctionDescriptor.ofVoid(ADDRESS);
    private static final FunctionDescriptor GET = FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT, ADDRESS);
    private static final FunctionDescriptor NEXT = FunctionDescriptor.of(JAVA_BOOLEAN, ADDRESS);
    private static final FunctionDescriptor REPORT_ENCODE = FunctionDescriptor.of(JAVA_INT, JAVA_INT, ADDRESS, JAVA_LONG,
            ADDRESS);

    final MethodHandle terminalNew;
    final MethodHandle terminalFree;
    final MethodHandle terminalSet;
    final MethodHandle terminalGet;
    final MethodHandle terminalResize;
    final MethodHandle terminalWrite;
    final MethodHandle terminalScroll;
    final MethodHandle terminalGridRef;
    final MethodHandle gridRefHyperlinkUri;
    final MethodHandle renderNew;
    final MethodHandle renderFree;
    final MethodHandle renderUpdate;
    final MethodHandle renderClean;
    final MethodHandle renderGet;
    final MethodHandle rowIteratorNew;
    final MethodHandle rowIteratorFree;
    final MethodHandle rowNext;
    final MethodHandle rowGet;
    final MethodHandle cellsNew;
    final MethodHandle cellsFree;
    final MethodHandle cellsNext;
    final MethodHandle cellsGet;
    final MethodHandle cellGet;
    final MethodHandle keyEncoderNew;
    final MethodHandle keyEncoderFree;
    final MethodHandle keyEncoderSetFromTerminal;
    final MethodHandle keyEncode;
    final MethodHandle keyEventNew;
    final MethodHandle keyEventFree;
    final MethodHandle keyEventAction;
    final MethodHandle keyEventKey;
    final MethodHandle keyEventMods;
    final MethodHandle pasteEncode;
    final MethodHandle focusEncode;
    final MethodHandle colorSchemeReportEncode;

    GhosttyBindings(Path library) {
        // The downcall handles hold the shared library's arena for the life of the bindings.
        Arena arena = Arena.ofShared();
        try {
            SymbolLookup lookup = SymbolLookup.libraryLookup(library, arena);
            terminalNew = link(lookup, "terminal_new", FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_SHORT, JAVA_SHORT));
            terminalFree = link(lookup, "terminal_free", FREE);
            terminalSet = link(lookup, "terminal_set", GET);
            terminalGet = link(lookup, "terminal_get", GET);
            terminalResize = link(lookup, "terminal_resize",
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_SHORT, JAVA_SHORT, JAVA_INT, JAVA_INT));
            terminalWrite = link(lookup, "terminal_vt_write", FunctionDescriptor.ofVoid(ADDRESS, ADDRESS, JAVA_LONG));
            terminalScroll = link(lookup, "terminal_scroll_viewport",
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, TAGGED_COORDINATE_LAYOUT));
            terminalGridRef = link(lookup, "terminal_grid_ref",
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, TAGGED_COORDINATE_LAYOUT, ADDRESS));
            gridRefHyperlinkUri = link(lookup, "grid_ref_hyperlink_uri",
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, JAVA_LONG, ADDRESS));
            renderNew = link(lookup, "render_state_new", CREATE);
            renderFree = link(lookup, "render_state_free", FREE);
            renderUpdate = link(lookup, "render_state_update", CREATE);
            renderClean = link(lookup, "render_state_clean", FunctionDescriptor.of(JAVA_INT, ADDRESS));
            renderGet = link(lookup, "render_state_get", GET);
            rowIteratorNew = link(lookup, "render_state_row_iterator_new", CREATE);
            rowIteratorFree = link(lookup, "render_state_row_iterator_free", FREE);
            rowNext = link(lookup, "render_state_row_iterator_next", NEXT);
            rowGet = link(lookup, "render_state_row_get", GET);
            cellsNew = link(lookup, "render_state_row_cells_new", CREATE);
            cellsFree = link(lookup, "render_state_row_cells_free", FREE);
            cellsNext = link(lookup, "render_state_row_cells_next", NEXT);
            cellsGet = link(lookup, "render_state_row_cells_get", GET);
            cellGet = link(lookup, "cell_get", FunctionDescriptor.of(JAVA_INT, JAVA_LONG, JAVA_INT, ADDRESS));
            keyEncoderNew = link(lookup, "key_encoder_new", CREATE);
            keyEncoderFree = link(lookup, "key_encoder_free", FREE);
            keyEncoderSetFromTerminal = link(lookup, "key_encoder_set_from_terminal", CREATE);
            keyEncode = link(lookup, "key_encoder_encode",
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, ADDRESS, ADDRESS, JAVA_LONG, ADDRESS));
            keyEventNew = link(lookup, "key_event_new", CREATE);
            keyEventFree = link(lookup, "key_event_free", FREE);
            keyEventAction = link(lookup, "key_event_set_action", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
            keyEventKey = link(lookup, "key_event_set_key", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_INT));
            keyEventMods = link(lookup, "key_event_set_mods", FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_SHORT));
            pasteEncode = link(lookup, "paste_encode",
                    FunctionDescriptor.of(JAVA_INT, ADDRESS, JAVA_LONG, JAVA_BOOLEAN, ADDRESS, JAVA_LONG, ADDRESS));
            focusEncode = link(lookup, "focus_encode", REPORT_ENCODE);
            colorSchemeReportEncode = link(lookup, "color_scheme_report_encode", REPORT_ENCODE);
        } catch (RuntimeException | Error e) {
            arena.close();
            throw e;
        }
    }

    private static MethodHandle link(SymbolLookup lookup, String name, FunctionDescriptor descriptor) {
        return LINKER.downcallHandle(lookup.findOrThrow("ghostty_" + name), descriptor);
    }
}
