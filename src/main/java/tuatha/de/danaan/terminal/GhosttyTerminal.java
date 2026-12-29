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

import static java.lang.foreign.MemorySegment.NULL;
import static java.lang.foreign.ValueLayout.ADDRESS;
import static java.lang.foreign.ValueLayout.JAVA_BOOLEAN;
import static java.lang.foreign.ValueLayout.JAVA_BYTE;
import static java.lang.foreign.ValueLayout.JAVA_INT;
import static java.lang.foreign.ValueLayout.JAVA_LONG;
import static java.lang.foreign.ValueLayout.JAVA_SHORT;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import tuatha.de.danaan.terminal.TerminalFrame.Cell;
import tuatha.de.danaan.terminal.TerminalFrame.Cursor;
import tuatha.de.danaan.terminal.TerminalSession.Key;
import tuatha.de.danaan.terminal.TerminalSession.Size;

/** Thread-confined terminal, render state, and key encoder backed by libghostty-vt. */
final class GhosttyTerminal implements AutoCloseable {

    private static final int OUT_OF_SPACE = -3;
    private static final int NO_VALUE = -4;
    private static final int UNSUPPORTED = -8;

    // The option and data identifiers below are from the headers in the pinned 1.0.2 ZIP.
    private static final int WRITE_PTY = 2;
    private static final int COLOR_SCHEME = 8;
    private static final int DEFAULT_FOREGROUND = 12;
    private static final int DEFAULT_BACKGROUND = 13;
    private static final int DEFAULT_CURSOR = 14;
    private static final int COLOR_PALETTE = 15;
    private static final int KITTY_IMAGE_STORAGE_LIMIT = 16;
    private static final int DESKTOP_NOTIFICATION = 30;
    private static final int TERMINAL_MODE = 37;
    private static final short BRACKETED_PASTE = 2004;
    private static final int FOCUS_MODE = 1004;
    private static final int COLOR_SCHEME_MODE = 2031;
    private static final int COLOR_SCHEME_LIGHT = 0;
    private static final int COLOR_SCHEME_DARK = 1;

    private static final int RENDER_COLUMNS = 1;
    private static final int RENDER_ROWS = 2;
    private static final int RENDER_ROW_ITERATOR = 4;
    private static final int RENDER_CURSOR = 18;
    private static final int RENDER_COLORS = 19;
    private static final int ROW_CELLS = 3;
    private static final int CELL_RAW = 1;
    private static final int CELL_STYLE = 2;
    private static final int CELL_GRAPHEMES = 4;
    private static final int CELL_BACKGROUND = 5;
    private static final int CELL_FOREGROUND = 6;
    private static final int CELL_WIDE = 3;
    private static final int CELL_HAS_HYPERLINK = 7;
    private static final int POINT_VIEWPORT = 1;
    private static final int BOLD = 1;
    private static final int ITALIC = 1 << 1;
    private static final int FAINT = 1 << 2;
    private static final int INVERSE = 1 << 4;
    private static final int INVISIBLE = 1 << 5;
    private static final int STRIKE = 1 << 6;
    private static final int UNDERLINE = 7 << 8;

    private static final int GRAPHEME_CAPACITY = 128;
    private static final int NOTIFICATION_TEXT_LIMIT = 64 * 1024;
    private static final MethodHandle PTY_REPLY = replyHandle();
    private static final MethodHandle DESKTOP_NOTIFICATION_CALLBACK = notificationHandle();
    private static final MethodHandle COLOR_SCHEME_CALLBACK = colorSchemeHandle();
    private static final byte[] NO_MOUSE = new byte[0];

    private final GhosttyBindings api;
    private final Consumer<byte[]> replies;
    private final BiConsumer<String, String> notifications;
    private final NushellColors nushell;
    private final Arena arena = Arena.ofConfined();
    private final MemorySegment pointer = arena.allocate(ADDRESS);
    private final MemorySegment number = arena.allocate(JAVA_LONG);
    private final MemorySegment scroll = arena.allocate(GhosttyBindings.TAGGED_COORDINATE_LAYOUT);
    private final MemorySegment gridPoint = arena.allocate(GhosttyBindings.TAGGED_COORDINATE_LAYOUT);
    private final MemorySegment gridRef = arena.allocate(GhosttyBindings.GRID_REF_LAYOUT);
    private final MemorySegment linkBytes = arena.allocate(8192);
    private final MemorySegment vtBytes = arena.allocate(8192);
    private final MemorySegment keyBytes = arena.allocate(128);
    private final MemorySegment rgb = arena.allocate(3);
    private final MemorySegment palette = arena.allocate(TerminalPalette.SIZE * 3L, 1);
    // Sized GhosttyRenderStateColors and GhosttyRenderStateCursor (8-byte aligned).
    private final MemorySegment colors = arena.allocate(792, 8);
    private final MemorySegment cursor = arena.allocate(24, 8);
    // GhosttyStyle (three 4-byte colors, uint16_t flags, uint16_t reserved).
    private final MemorySegment style = arena.allocate(16, 2);
    private final MemorySegment codepoints = arena.allocate(JAVA_INT, GRAPHEME_CAPACITY);
    private final MemorySegment graphemes = arena.allocate(24, 8);
    private final MemorySegment mode = arena.allocate(4, 2);
    private final MemorySegment reportBytes = arena.allocate(16);
    private final MemorySegment reportWritten = arena.allocate(JAVA_LONG);

    private MemorySegment terminal = NULL;
    private MemorySegment render = NULL;
    private MemorySegment rows = NULL;
    private MemorySegment cells = NULL;
    private MemorySegment encoder = NULL;
    private MemorySegment keyEvent = NULL;
    private MemorySegment notificationStub;
    private Throwable replyFailure;
    private Throwable notificationFailure;
    private boolean focusKnown;
    private boolean focusGained;
    private boolean focusReporting;
    private int colorScheme = COLOR_SCHEME_LIGHT;
    private NushellColors.Styles nushellStyles;

    GhosttyTerminal(GhosttyBindings api, Size size, Consumer<byte[]> replies) {
        this(api, size, replies, (title, body) -> {
        });
    }

    GhosttyTerminal(GhosttyBindings api, Size size, Consumer<byte[]> replies,
            BiConsumer<String, String> notifications) {
        this(api, size, replies, notifications, null);
    }

    GhosttyTerminal(GhosttyBindings api, Size size, Consumer<byte[]> replies,
            BiConsumer<String, String> notifications, NushellColors nushell) {
        this.api = api;
        this.replies = replies;
        this.notifications = notifications;
        this.nushell = nushell;
        try {
            check("terminal_new", (int) api.terminalNew.invokeExact(NULL, pointer, (short) size.columns(), (short) size.rows()));
            terminal = pointer.get(ADDRESS, 0);
            render = create("render_state_new", api.renderNew);
            rows = create("row_iterator_new", api.rowIteratorNew);
            cells = create("row_cells_new", api.cellsNew);
            encoder = create("key_encoder_new", api.keyEncoderNew);
            keyEvent = create("key_event_new", api.keyEventNew);
            check("key_event_set_action", (int) api.keyEventAction.invokeExact(keyEvent, 1)); // press
            set(WRITE_PTY, GhosttyBindings.LINKER.upcallStub(PTY_REPLY.bindTo(this), GhosttyBindings.WRITE_PTY_CALLBACK, arena));
            set(COLOR_SCHEME, GhosttyBindings.LINKER.upcallStub(COLOR_SCHEME_CALLBACK.bindTo(this),
                    GhosttyBindings.COLOR_SCHEME_CALLBACK, arena));
            notificationStub = GhosttyBindings.LINKER.upcallStub(DESKTOP_NOTIFICATION_CALLBACK.bindTo(this),
                    GhosttyBindings.DESKTOP_NOTIFICATION_CALLBACK, arena);
            int desktopNotification = query(api.terminalSet, terminal, DESKTOP_NOTIFICATION, notificationStub);
            if (desktopNotification != UNSUPPORTED) {
                check("desktop_notification", desktopNotification);
            }
            applyTheme();
            // This surface draws text only. Do not accept or store Kitty images.
            number.set(JAVA_LONG, 0, 0);
            int images = query(api.terminalSet, terminal, KITTY_IMAGE_STORAGE_LIMIT, number);
            if (images != UNSUPPORTED) {
                check("kitty_image_storage_limit", images);
            }
            colors.set(JAVA_LONG, 0, colors.byteSize());
            cursor.set(JAVA_LONG, 0, cursor.byteSize());
            gridPoint.set(JAVA_INT, 0, POINT_VIEWPORT);
            graphemes.set(ADDRESS, 0, codepoints);
            graphemes.set(JAVA_LONG, 8, GRAPHEME_CAPACITY);
            resize(size);
        } catch (Throwable e) {
            try {
                close();
            } catch (RuntimeException | Error cleanup) {
                e.addSuppressed(cleanup);
            }
            throw unchecked(e);
        }
    }

    void write(byte[] bytes) {
        try {
            MemorySegment source = MemorySegment.ofArray(bytes);
            int offset = 0;
            while (offset < bytes.length) {
                long length = Math.min(vtBytes.byteSize(), bytes.length - offset);
                MemorySegment.copy(source, offset, vtBytes, 0, length);
                api.terminalWrite.invokeExact(terminal, vtBytes, length);
                checkReply();
                refreshFocusReporting();
                offset += (int) length;
            }
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    /**
     * Reports a window focus change to the running program when it enabled focus tracking
     * (DEC mode 1004). Programs use these reports to suppress notifications while visible.
     */
    void focus(boolean gained) {
        try {
            focusGained = gained;
            focusKnown = true;
            if (modeEnabled(FOCUS_MODE)) {
                sendFocus();
            }
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    /** Sends the current focus state once the program turns focus tracking on. */
    private void refreshFocusReporting() {
        try {
            boolean reporting = modeEnabled(FOCUS_MODE);
            if (reporting != focusReporting) {
                focusReporting = reporting;
                if (reporting && focusKnown) {
                    sendFocus();
                }
            }
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    private void sendFocus() throws Throwable {
        sendReport("focus_encode", api.focusEncode, focusGained ? 0 : 1);
    }

    private void sendReport(String operation, MethodHandle encoder, int value) throws Throwable {
        reportWritten.set(JAVA_LONG, 0, 0);
        check(operation, (int) encoder.invokeExact(value, reportBytes, reportBytes.byteSize(), reportWritten));
        long written = reportWritten.get(JAVA_LONG, 0);
        if (written > 0) {
            replies.accept(reportBytes.asSlice(0, written).toArray(JAVA_BYTE));
        }
    }

    void resize(Size size) {
        try {
            check("terminal_resize", (int) api.terminalResize.invokeExact(terminal, (short) size.columns(),
                    (short) size.rows(), size.cellWidth(), size.cellHeight()));
            checkReply();
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    /** Applies the palette before reporting a light/dark change to subscribed programs. */
    void applyTheme() {
        try {
            TerminalPalette theme = TerminalPalette.current();
            if (nushell != null) {
                nushellStyles = nushell.styles(theme);
            }
            setColor(DEFAULT_FOREGROUND, theme.foreground());
            setColor(DEFAULT_BACKGROUND, theme.background());
            setColor(DEFAULT_CURSOR, theme.cursor());
            byte[] colors = theme.colors();
            MemorySegment.copy(MemorySegment.ofArray(colors), 0, palette, 0, colors.length);
            check("color_palette", (int) api.terminalSet.invokeExact(terminal, COLOR_PALETTE, palette));
            int nextScheme = theme.dark() ? COLOR_SCHEME_DARK : COLOR_SCHEME_LIGHT;
            if (nextScheme != colorScheme) {
                colorScheme = nextScheme;
                if (modeEnabled(COLOR_SCHEME_MODE)) {
                    sendReport("color_scheme_report_encode", api.colorSchemeReportEncode, colorScheme);
                }
            }
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    /** Whether the running program turned on the given DEC private mode. */
    private boolean modeEnabled(int code) throws Throwable {
        mode.set(JAVA_SHORT, 0, (short) code);
        int result = query(api.terminalGet, terminal, TERMINAL_MODE, mode);
        return result == 0 && mode.get(JAVA_BOOLEAN, 2);
    }

    /** Encodes one pointer event using the mouse protocol the running program selected. */
    byte[] mouse(TerminalSession.MouseAction action, TerminalSession.MouseButton button, int column, int row,
            boolean shift, boolean alt, boolean control) {
        try {
            boolean x10 = modeEnabled(9);
            boolean tracking = modeEnabled(1000) || modeEnabled(1002) || modeEnabled(1003);
            if (!tracking && !(x10 && action == TerminalSession.MouseAction.PRESS)) {
                return NO_MOUSE;
            }
            if (action == TerminalSession.MouseAction.MOTION
                    && !(modeEnabled(1003) || (modeEnabled(1002) && button != TerminalSession.MouseButton.NONE))) {
                return NO_MOUSE;
            }
            if (action == TerminalSession.MouseAction.RELEASE && !tracking) {
                return NO_MOUSE; // X10 reports button presses only.
            }
            int base = switch (button) {
            case LEFT -> 0;
            case MIDDLE -> 1;
            case RIGHT -> 2;
            case NONE -> 3;
            };
            boolean sgr = modeEnabled(1006);
            int code;
            if (action == TerminalSession.MouseAction.MOTION) {
                code = base | 32;
            } else if (action == TerminalSession.MouseAction.RELEASE && !sgr) {
                code = 3;
            } else {
                code = base;
            }
            if (shift) {
                code += 4;
            }
            if (alt) {
                code += 8;
            }
            if (control) {
                code += 16;
            }
            int x = column + 1, y = row + 1;
            if (sgr) {
                return sgrMouse(code, x, y, action == TerminalSession.MouseAction.RELEASE);
            }
            if (modeEnabled(1015)) {
                return urxvtMouse(code, x, y);
            }
            return conventionalMouse(code, x, y);
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    /** Encodes a wheel notch when the program tracks the mouse, or an empty array to scroll here. */
    byte[] wheel(int rows, int column, int row, boolean shift, boolean alt, boolean control) {
        try {
            if (rows == 0 || !(modeEnabled(1000) || modeEnabled(1002) || modeEnabled(1003))) {
                return NO_MOUSE;
            }
            int code = rows < 0 ? 64 : 65;
            if (shift) {
                code += 4;
            }
            if (alt) {
                code += 8;
            }
            if (control) {
                code += 16;
            }
            int x = column + 1, y = row + 1;
            if (modeEnabled(1006)) {
                return sgrMouse(code, x, y, false);
            }
            if (modeEnabled(1015)) {
                return urxvtMouse(code, x, y);
            }
            return conventionalMouse(code, x, y);
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    private static byte[] sgrMouse(int code, int column, int row, boolean release) {
        return ("\u001b[<" + code + ";" + column + ";" + row + (release ? "m" : "M"))
                .getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] urxvtMouse(int code, int column, int row) {
        return ("\u001b[" + code + ";" + column + ";" + row + "M").getBytes(StandardCharsets.US_ASCII);
    }

    private static byte[] conventionalMouse(int code, int column, int row) {
        return new byte[] {0x1B, '[', 'M', (byte) (code + 32), (byte) (column + 32), (byte) (row + 32)};
    }

    void scroll(int rows) {
        scroll(2, rows); // GHOSTTY_TERMINAL_SCROLL_VIEWPORT_DELTA
    }

    void scrollToBottom() {
        scroll(1, 0); // GHOSTTY_TERMINAL_SCROLL_VIEWPORT_BOTTOM
    }

    private void scroll(int tag, long delta) {
        scroll.set(JAVA_INT, 0, tag);
        scroll.set(JAVA_LONG, 8, delta);
        try {
            check("terminal_scroll_viewport", (int) api.terminalScroll.invokeExact(terminal, scroll));
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    TerminalFrame frame() {
        try {
            check("render_state_update", (int) api.renderUpdate.invokeExact(render, terminal));
            int columns = dimension(RENDER_COLUMNS);
            int rowCount = dimension(RENDER_ROWS);
            renderGet(RENDER_COLORS, colors);
            int background = rgb(colors, 8);
            int foreground = rgb(colors, 11);
            int cursorColor = colors.get(JAVA_BOOLEAN, 17) ? rgb(colors, 14) : foreground;
            renderGet(RENDER_CURSOR, cursor);
            boolean hasCursor = cursor.get(JAVA_BOOLEAN, 8) && cursor.get(JAVA_BOOLEAN, 15);
            int cursorColumn = hasCursor ? Short.toUnsignedInt(cursor.get(JAVA_SHORT, 10)) : -1;
            int cursorRow = hasCursor ? Short.toUnsignedInt(cursor.get(JAVA_SHORT, 12)) : -1;
            Cursor shape = !hasCursor ? Cursor.HIDDEN : switch (cursor.get(JAVA_INT, 20)) {
            case 0 -> Cursor.BAR;
            case 2 -> Cursor.UNDERLINE;
            default -> Cursor.BLOCK;
            };

            List<Cell> grid = new ArrayList<>(columns * rowCount);
            Cell blank = new Cell("", foreground, background, 1, false, false, false, false);
            pointer.set(ADDRESS, 0, rows);
            renderGet(RENDER_ROW_ITERATOR, pointer);
            for (int row = 0; (boolean) api.rowNext.invokeExact(rows); row++) {
                pointer.set(ADDRESS, 0, cells);
                check("render_state_row_get", query(api.rowGet, rows, ROW_CELLS, pointer));
                for (int column = 0; (boolean) api.cellsNext.invokeExact(cells); column++) {
                    grid.add(readCell(blank, column, row));
                }
            }
            check("render_state_clean", (int) api.renderClean.invokeExact(render));
            TerminalFrame.Mouse mouse = new TerminalFrame.Mouse(
                    modeEnabled(1000) || modeEnabled(1002) || modeEnabled(1003),
                    modeEnabled(9),
                    modeEnabled(1006),
                    modeEnabled(1015),
                    modeEnabled(1003),
                    modeEnabled(1002));
            return new TerminalFrame(columns, rowCount, foreground, background, cursorColor, cursorColumn,
                    cursorRow, shape, grid, mouse);
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    private Cell readCell(Cell blank, int column, int row) throws Throwable {
        check("row_cells_raw", query(api.cellsGet, cells, CELL_RAW, number));
        long raw = number.get(JAVA_LONG, 0);
        check("cell_wide", (int) api.cellGet.invokeExact(raw, CELL_WIDE, number));
        int width = switch (number.get(JAVA_INT, 0)) {
        case 1 -> 2;
        case 2, 3 -> 0;
        default -> 1;
        };
        int fg = cellColor(CELL_FOREGROUND, blank.foreground());
        int bg = cellColor(CELL_BACKGROUND, blank.background());
        check("row_cells_style", query(api.cellsGet, cells, CELL_STYLE, style));
        int flags = Short.toUnsignedInt(style.get(JAVA_SHORT, 12));
        if (nushellStyles != null) {
            if (nushellStyles.isPrompt(fg)) {
                flags |= BOLD;
            }
            fg = nushellStyles.color(fg);
            bg = nushellStyles.color(bg);
        }
        if ((flags & INVERSE) != 0) {
            int oldForeground = fg;
            fg = bg;
            bg = oldForeground;
        }
        if ((flags & FAINT) != 0) {
            fg = ((fg & 0xfefefe) >>> 1) + ((bg & 0xfefefe) >>> 1);
        }
        String text = width == 0 || (flags & INVISIBLE) != 0 ? "" : grapheme();
        URI link = width == 0 || (flags & INVISIBLE) != 0 ? null : hyperlink(raw, column, row);
        if (link == null && text.isEmpty() && flags == 0 && width == 1 && fg == blank.foreground() && bg == blank.background()) {
            return blank;
        }
        return new Cell(text, fg, bg, width, (flags & BOLD) != 0, (flags & ITALIC) != 0,
                (flags & UNDERLINE) != 0, (flags & STRIKE) != 0, link);
    }

    private URI hyperlink(long raw, int column, int row) throws Throwable {
        check("cell_has_hyperlink", (int) api.cellGet.invokeExact(raw, CELL_HAS_HYPERLINK, number));
        if (!number.get(JAVA_BOOLEAN, 0)) {
            return null;
        }
        gridPoint.set(JAVA_SHORT, 8, (short) column);
        gridPoint.set(JAVA_INT, 12, row);
        if ((int) api.terminalGridRef.invokeExact(terminal, gridPoint, gridRef) != 0
                || (int) api.gridRefHyperlinkUri.invokeExact(gridRef, linkBytes, linkBytes.byteSize(), number) != 0) {
            return null;
        }
        long length = number.get(JAVA_LONG, 0);
        if (length <= 0 || length > linkBytes.byteSize()) {
            return null;
        }
        try {
            URI uri = URI.create(new String(linkBytes.asSlice(0, length).toArray(JAVA_BYTE), StandardCharsets.UTF_8));
            String scheme = uri.getScheme();
            // OSC 8 comes from the running program; only let it target web pages.
            if (uri.getHost() != null && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) {
                return uri;
            }
        } catch (IllegalArgumentException ignored) {
            // Leave malformed destinations as ordinary terminal text.
        }
        return null;
    }

    private String grapheme() throws Throwable {
        int result = query(api.cellsGet, cells, CELL_GRAPHEMES, graphemes);
        if (result != OUT_OF_SPACE) {
            check("row_cells_graphemes", result);
        }
        int length = (int) Math.min(graphemes.get(JAVA_LONG, 16), GRAPHEME_CAPACITY);
        if (length == 0) {
            return "";
        }
        if (length == 1) {
            return Character.toString(codepoints.getAtIndex(JAVA_INT, 0));
        }
        StringBuilder text = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            text.appendCodePoint(codepoints.getAtIndex(JAVA_INT, i));
        }
        return text.toString();
    }

    byte[] key(Key key, boolean shift, boolean alt, boolean control) {
        short modifiers = (short) ((shift ? 1 : 0) | (control ? 2 : 0) | (alt ? 4 : 0));
        try {
            check("key_encoder_set_from_terminal", (int) api.keyEncoderSetFromTerminal.invokeExact(encoder, terminal));
            check("key_event_set_key", (int) api.keyEventKey.invokeExact(keyEvent, nativeKey(key)));
            check("key_event_set_mods", (int) api.keyEventMods.invokeExact(keyEvent, modifiers));
            check("key_encoder_encode", (int) api.keyEncode.invokeExact(encoder, keyEvent, keyBytes,
                    keyBytes.byteSize(), number));
            return keyBytes.asSlice(0, number.get(JAVA_LONG, 0)).toArray(JAVA_BYTE);
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    private static int nativeKey(Key key) {
        return switch (key) {
        case BACKSPACE -> 53;
        case ENTER -> 58;
        case TAB -> 64;
        case DELETE -> 68;
        case END -> 69;
        case HOME -> 71;
        case INSERT -> 72;
        case PAGE_DOWN -> 73;
        case PAGE_UP -> 74;
        case DOWN -> 75;
        case LEFT -> 76;
        case RIGHT -> 77;
        case UP -> 78;
        case ESCAPE -> 120;
        case F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12 -> 121 + key.ordinal() - Key.F1.ordinal();
        };
    }

    byte[] paste(String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length == 0) {
            return bytes;
        }
        try (Arena temporary = Arena.ofConfined()) {
            mode.set(JAVA_SHORT, 0, BRACKETED_PASTE);
            check("terminal_get_mode", query(api.terminalGet, terminal, TERMINAL_MODE, mode));
            boolean bracketed = mode.get(JAVA_BOOLEAN, 2);
            MemorySegment source = temporary.allocateFrom(JAVA_BYTE, bytes);
            // Bracketed paste adds two six-byte delimiters.
            MemorySegment encoded = temporary.allocate(bytes.length + (bracketed ? 12L : 0L));
            check("paste_encode", (int) api.pasteEncode.invokeExact(source, source.byteSize(), bracketed, encoded,
                    encoded.byteSize(), number));
            return encoded.asSlice(0, number.get(JAVA_LONG, 0)).toArray(JAVA_BYTE);
        } catch (Throwable e) {
            throw unchecked(e);
        }
    }

    private MemorySegment create(String name, MethodHandle create) throws Throwable {
        check(name, (int) create.invokeExact(NULL, pointer));
        return pointer.get(ADDRESS, 0);
    }

    private void set(int option, MemorySegment value) throws Throwable {
        check("terminal_set(" + option + ")", query(api.terminalSet, terminal, option, value));
    }

    private void setColor(int option, int color) throws Throwable {
        rgb.set(JAVA_BYTE, 0, (byte) (color >>> 16));
        rgb.set(JAVA_BYTE, 1, (byte) (color >>> 8));
        rgb.set(JAVA_BYTE, 2, (byte) color);
        set(option, rgb);
    }

    private void renderGet(int data, MemorySegment out) throws Throwable {
        check("render_state_get", query(api.renderGet, render, data, out));
    }

    private int dimension(int data) throws Throwable {
        renderGet(data, number);
        return Short.toUnsignedInt(number.get(JAVA_SHORT, 0));
    }

    private int cellColor(int data, int fallback) throws Throwable {
        int result = query(api.cellsGet, cells, data, rgb);
        if (result == NO_VALUE) {
            return fallback;
        }
        check("row_cells_color", result);
        return rgb(rgb, 0);
    }

    private static int query(MethodHandle function, MemorySegment object, int type, MemorySegment out) throws Throwable {
        return (int) function.invokeExact(object, type, out);
    }

    private static int rgb(MemorySegment buffer, long offset) {
        return (Byte.toUnsignedInt(buffer.get(JAVA_BYTE, offset)) << 16)
                | (Byte.toUnsignedInt(buffer.get(JAVA_BYTE, offset + 1)) << 8)
                | Byte.toUnsignedInt(buffer.get(JAVA_BYTE, offset + 2));
    }

    private static void check(String operation, int result) {
        if (result != 0) {
            throw new IllegalStateException("libghostty-vt " + operation + ": " + result);
        }
    }

    private void reply(MemorySegment ignoredTerminal, MemorySegment ignoredUserdata, MemorySegment bytes, long length) {
        try {
            if (replyFailure == null && length > 0) {
                replies.accept(bytes.reinterpret(length).toArray(JAVA_BYTE));
            }
        } catch (Throwable e) {
            // An upcall cannot unwind through the native parser. Report the error after it returns.
            replyFailure = e;
        }
    }

    private void notification(MemorySegment ignoredTerminal, MemorySegment ignoredUserdata, MemorySegment request) {
        try {
            MemorySegment notification = request.reinterpret(32);
            notifications.accept(text(notification, 0), text(notification, 16));
        } catch (Throwable e) {
            // Copying the borrowed strings can fail; surface the error after the native call returns.
            notificationFailure = e;
        }
    }

    private boolean colorScheme(MemorySegment ignoredTerminal, MemorySegment ignoredUserdata, MemorySegment out) {
        try {
            out.reinterpret(JAVA_INT.byteSize()).set(JAVA_INT, 0, colorScheme);
            return true;
        } catch (Throwable e) {
            replyFailure = e;
            return false;
        }
    }

    /** Copies one GhosttyString field out of a borrowed native struct. */
    private static String text(MemorySegment struct, long offset) {
        MemorySegment pointer = struct.get(ADDRESS, offset);
        long length = struct.get(JAVA_LONG, offset + 8);
        if (pointer.address() == 0 || length <= 0) {
            return "";
        }
        return new String(pointer.reinterpret(Math.min(length, NOTIFICATION_TEXT_LIMIT)).toArray(JAVA_BYTE),
                StandardCharsets.UTF_8);
    }

    private void checkReply() {
        Throwable error = notificationFailure != null ? notificationFailure : replyFailure;
        notificationFailure = null;
        replyFailure = null;
        if (error != null) {
            throw unchecked(error);
        }
    }

    private static MethodHandle replyHandle() {
        try {
            return MethodHandles.lookup().findVirtual(GhosttyTerminal.class, "reply", MethodType.methodType(void.class,
                    MemorySegment.class, MemorySegment.class, MemorySegment.class, long.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static MethodHandle notificationHandle() {
        try {
            return MethodHandles.lookup().findVirtual(GhosttyTerminal.class, "notification",
                    MethodType.methodType(void.class, MemorySegment.class, MemorySegment.class, MemorySegment.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static MethodHandle colorSchemeHandle() {
        try {
            return MethodHandles.lookup().findVirtual(GhosttyTerminal.class, "colorScheme",
                    MethodType.methodType(boolean.class, MemorySegment.class, MemorySegment.class, MemorySegment.class));
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static RuntimeException unchecked(Throwable error) {
        if (error instanceof RuntimeException runtime) {
            return runtime;
        }
        if (error instanceof Error fatal) {
            throw fatal;
        }
        return new IllegalStateException("libghostty-vt の呼び出しに失敗しました。", error);
    }

    @Override
    public void close() {
        if (!arena.scope().isAlive()) {
            return;
        }
        try {
            // The C destructors accept NULL, including after partially successful construction.
            api.keyEventFree.invokeExact(keyEvent);
            api.keyEncoderFree.invokeExact(encoder);
            api.cellsFree.invokeExact(cells);
            api.rowIteratorFree.invokeExact(rows);
            api.renderFree.invokeExact(render);
            api.terminalFree.invokeExact(terminal);
        } catch (Throwable e) {
            throw unchecked(e);
        } finally {
            arena.close();
        }
    }
}
