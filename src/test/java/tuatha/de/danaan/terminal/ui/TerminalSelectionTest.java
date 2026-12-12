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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Point;
import java.util.List;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.terminal.TerminalFrame;
import tuatha.de.danaan.terminal.TerminalFrame.Cell;
import tuatha.de.danaan.terminal.TerminalFrame.Cursor;
import tuatha.de.danaan.terminal.TerminalFrame.Mouse;
import tuatha.de.danaan.terminal.ui.TerminalSelection;

class TerminalSelectionTest {

    private final TerminalFrame frame = new TerminalFrame(5, 2, 0, 0, 0, 0, 0, Cursor.HIDDEN, List.of(
            cell("H"), cell("e"), cell("l"), cell("l"), cell("o"),
            wide("漢"), spacer(), cell("x"), blank(), blank()), Mouse.NONE);

    @Test
    void copiesPartialRows() {
        assertEquals("Hell", TerminalSelection.text(frame, new Point(0, 0), new Point(3, 0)));
        assertEquals("ello", TerminalSelection.text(frame, new Point(1, 0), new Point(4, 0)));
    }

    @Test
    void joinsSelectedRowsWithNewlines() {
        assertEquals("llo\n漢x", TerminalSelection.text(frame, new Point(2, 0), new Point(2, 1)));
    }

    @Test
    void keepsWideGlyphsWhole() {
        assertEquals("漢x", TerminalSelection.text(frame, new Point(1, 1), new Point(2, 1)));
        assertEquals("漢", TerminalSelection.text(frame, new Point(0, 1), new Point(0, 1)));
        assertEquals("漢", TerminalSelection.text(frame, new Point(1, 1), new Point(1, 1)));
    }

    @Test
    void trimsTrailingBlanks() {
        assertEquals("", TerminalSelection.text(frame, new Point(3, 1), new Point(4, 1)));
    }

    private static Cell cell(String text) {
        return new Cell(text, 0, 0, 1, false, false, false, false);
    }

    private static Cell wide(String text) {
        return new Cell(text, 0, 0, 2, false, false, false, false);
    }

    private static Cell spacer() {
        return new Cell("", 0, 0, 0, false, false, false, false);
    }

    private static Cell blank() {
        return cell("");
    }
}
