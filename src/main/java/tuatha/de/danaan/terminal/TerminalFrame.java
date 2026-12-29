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

import java.net.URI;
import java.util.List;

/** A copy of the visible terminal grid; safe to paint without holding any native resources. */
public record TerminalFrame(int columns, int rows, int foreground, int background, int cursorColor,
        int cursorColumn, int cursorRow, Cursor cursor, List<Cell> cells, Mouse mouse) {

    public TerminalFrame {
        cells = List.copyOf(cells);
        if (cells.size() != columns * rows) {
            throw new IllegalArgumentException("Terminal frame does not match its grid size");
        }
    }

    public enum Cursor {
        HIDDEN, BLOCK, BAR, UNDERLINE
    }

    /** A wide grapheme's second grid column opens the same link as its first column. */
    public URI hyperlinkAt(int column, int row) {
        int index = row * columns + column;
        Cell cell = cells.get(index);
        if (cell.width() == 0 && column > 0 && cells.get(index - 1).width() == 2) {
            cell = cells.get(index - 1);
        }
        return cell.hyperlink();
    }

    /** Colors are packed RGB. Width is 0 for a spacer and 1 or 2 for a drawable grapheme. */
    public record Cell(String text, int foreground, int background, int width, boolean bold,
            boolean italic, boolean underline, boolean strikethrough, URI hyperlink) {

        public Cell(String text, int foreground, int background, int width, boolean bold,
                boolean italic, boolean underline, boolean strikethrough) {
            this(text, foreground, background, width, bold, italic, underline, strikethrough, null);
        }
    }

    /**
     * Which mouse protocols the running program enabled. A click is only reported when the program
     * asked for it, so ordinary shells keep their text selection behaviour.
     */
    public record Mouse(boolean tracking, boolean x10, boolean sgr, boolean urxvt, boolean anyMotion,
            boolean buttonMotion) {

        public static final Mouse NONE = new Mouse(false, false, false, false, false, false);
    }
}
