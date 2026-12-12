/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal.ui;

import java.awt.Point;
import java.util.List;

import tuatha.de.danaan.terminal.TerminalFrame;

/** Turns a linear range of terminal cells into the text placed on the clipboard. */
final class TerminalSelection {

    private TerminalSelection() {
    }

    /**
     * Copies the cells from {@code start} through {@code end}, trimming trailing blanks from each
     * row. A range which touches either half of a wide glyph keeps the glyph once.
     */
    static String text(TerminalFrame frame, Point start, Point end) {
        int columns = frame.columns();
        List<TerminalFrame.Cell> cells = frame.cells();
        StringBuilder text = new StringBuilder();
        for (int row = start.y; row <= end.y; row++) {
            int rowStart = row == start.y ? start.x : 0;
            int rowEnd = row == end.y ? end.x : columns - 1;
            while (rowStart > 0 && cells.get(row * columns + rowStart).width() == 0) {
                rowStart--;
            }
            while (rowEnd > 0 && cells.get(row * columns + rowEnd).width() == 0) {
                rowEnd--;
            }
            if (rowEnd < rowStart) {
                continue;
            }
            StringBuilder line = new StringBuilder();
            for (int col = rowStart; col <= rowEnd; col++) {
                TerminalFrame.Cell cell = cells.get(row * columns + col);
                if (cell.width() == 0) {
                    continue;
                }
                line.append(cell.text() == null || cell.text().isEmpty() ? " " : cell.text());
            }
            text.append(line.toString().stripTrailing());
            if (row < end.y) {
                text.append('\n');
            }
        }
        return text.toString();
    }
}
