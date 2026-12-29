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

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.URI;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import javax.swing.SwingUtilities;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;

import laevatain.preference.Theme;
import tuatha.de.danaan.terminal.GhosttyNative;
import tuatha.de.danaan.terminal.GhosttyTerminal;
import tuatha.de.danaan.terminal.TerminalFrame;
import tuatha.de.danaan.terminal.TerminalFrame.Cell;
import tuatha.de.danaan.terminal.TerminalFrame.Cursor;
import tuatha.de.danaan.terminal.TerminalSession.Key;
import tuatha.de.danaan.terminal.TerminalSession.MouseAction;
import tuatha.de.danaan.terminal.TerminalSession.MouseButton;
import tuatha.de.danaan.terminal.TerminalSession.Size;

@EnabledOnOs(OS.WINDOWS)
@EnabledIfSystemProperty(named = "danaan.test.terminal", matches = "true")
class GhosttyTerminalTest {

    @BeforeAll
    static void supported() {
        assumeTrue(GhosttyNative.supported());
    }

    @Test
    void copiesStreamingUnicodeAnsiStyleAndCursorIntoJavaGrid() throws IOException {
        try (GhosttyTerminal vt = new GhosttyTerminal(GhosttyNative.bindings(), new Size(12, 3, 9, 18), bytes -> {})) {
            vt.write("\033[1;3;4;9;38;2;18;52;86;48;2;6;7;8m".getBytes(UTF_8));
            byte[] text = "漢e\u0301".getBytes(UTF_8);
            vt.write(Arrays.copyOfRange(text, 0, 2));
            vt.write(Arrays.copyOfRange(text, 2, text.length));

            TerminalFrame frame = vt.frame();
            assertEquals(12, frame.columns());
            assertEquals(3, frame.rows());
            Cell first = frame.cells().getFirst();
            assertEquals("漢", first.text());
            assertEquals(2, first.width());
            assertEquals(0, frame.cells().get(1).width());
            assertEquals("e\u0301", frame.cells().get(2).text());
            assertEquals(0x123456, first.foreground());
            assertEquals(0x060708, first.background());
            assertTrue(first.bold() && first.italic() && first.underline() && first.strikethrough());
            assertEquals(3, frame.cursorColumn());
            assertEquals(0, frame.cursorRow());
            assertNotEquals(Cursor.HIDDEN, frame.cursor());

            vt.write("\033[?25l".getBytes(UTF_8));
            vt.resize(new Size(17, 4, 10, 20));
            TerminalFrame resized = vt.frame();
            assertEquals(17 * 4, resized.cells().size());
            assertEquals(Cursor.HIDDEN, resized.cursor());
            assertEquals("漢", frame.cells().getFirst().text());
        }
    }

    @Test
    void preservesOsc8LinksAcrossWritesAndScrollback() throws IOException {
        try (GhosttyTerminal vt = new GhosttyTerminal(GhosttyNative.bindings(), new Size(16, 2, 9, 18), bytes -> {})) {
            URI console = URI.create("https://console.cloud.google.com/");
            vt.write("\033]8;id=cloud;https://console.cloud.".getBytes(UTF_8));
            vt.write("google.com/\033\\漢Cloud\033]8;;\033\\ X".getBytes(UTF_8));

            TerminalFrame frame = vt.frame();
            assertEquals("漢", frame.cells().getFirst().text());
            assertEquals(console, frame.cells().getFirst().hyperlink());
            assertEquals(console, frame.hyperlinkAt(1, 0));
            assertEquals(console, frame.cells().get(2).hyperlink());
            assertNull(frame.cells().get(7).hyperlink());

            vt.write("\r\nB\r\nC".getBytes(UTF_8));
            assertNull(vt.frame().cells().getFirst().hyperlink());
            vt.scroll(-1);
            assertEquals(console, vt.frame().cells().getFirst().hyperlink());
        }
    }

    @Test
    void doesNotExposeNonHttpOsc8TargetsAsClickableLinks() throws IOException {
        try (GhosttyTerminal vt = new GhosttyTerminal(GhosttyNative.bindings(), new Size(16, 2, 9, 18), bytes -> {})) {
            vt.write("\033]8;;file:///test\007X\033]8;;\007\033]8;;http://example.com\007Y\033]8;;\007".getBytes(UTF_8));

            TerminalFrame frame = vt.frame();
            assertNull(frame.cells().getFirst().hyperlink());
            assertEquals(URI.create("http://example.com"), frame.cells().get(1).hyperlink());
        }
    }

    @Test
    void answersCursorReportAndUsesCurrentModesForKeysPasteAndScroll() throws IOException {
        ByteArrayOutputStream replies = new ByteArrayOutputStream();
        try (GhosttyTerminal vt = new GhosttyTerminal(GhosttyNative.bindings(), new Size(12, 2, 9, 18), replies::writeBytes)) {
            assertArrayEquals("\033[A".getBytes(UTF_8), vt.key(Key.UP, false, false, false));
            vt.write("A\033[6n\033[?1h\033[?2004h".getBytes(UTF_8));
            assertEquals("\033[1;2R", replies.toString(UTF_8));
            assertArrayEquals("\033OA".getBytes(UTF_8), vt.key(Key.UP, false, false, false));
            assertArrayEquals("\033[200~hello\033[201~".getBytes(UTF_8), vt.paste("hello"));

            vt.write("\r\nB\r\nC\r\nD".getBytes(UTF_8));
            assertEquals("C", vt.frame().cells().getFirst().text());
            vt.scroll(-2);
            assertEquals("A", vt.frame().cells().getFirst().text());
            vt.scrollToBottom();
            assertEquals("C", vt.frame().cells().getFirst().text());
        }
    }

    @Test
    void reportsDesktopNotificationsAndWindowFocus() throws IOException {
        ByteArrayOutputStream replies = new ByteArrayOutputStream();
        List<String> notifications = new ArrayList<>();
        try (GhosttyTerminal vt = new GhosttyTerminal(GhosttyNative.bindings(), new Size(40, 5, 9, 18),
                replies::writeBytes, (title, body) -> notifications.add(title + "|" + body))) {
            vt.write("\033]777;notify;Session done;Build finished\007".getBytes(UTF_8));
            assertEquals(List.of("Session done|Build finished"), notifications);

            vt.write("\033]9;Permission needs input\007".getBytes(UTF_8));
            assertEquals("|Permission needs input", notifications.get(1));

            vt.write("\033]9;4;1;50\007".getBytes(UTF_8));
            vt.write("\033]9;9;C:\\temp\007".getBytes(UTF_8));
            assertEquals(2, notifications.size());

            vt.focus(false);
            assertEquals("", replies.toString(UTF_8));

            vt.write("\033[?1004h".getBytes(UTF_8));
            assertEquals("\033[O", replies.toString(UTF_8));

            vt.focus(true);
            assertEquals("\033[O\033[I", replies.toString(UTF_8));

            vt.write("\033[?1004l".getBytes(UTF_8));
            vt.focus(false);
            assertEquals("\033[O\033[I", replies.toString(UTF_8));
        }
    }

    @Test
    void answersColorSchemeQueriesAndReportsChangesOnlyWhileSubscribed() throws Exception {
        String previous = Theme.themeId();
        ByteArrayOutputStream replies = new ByteArrayOutputStream();
        SwingUtilities.invokeAndWait(() -> Theme.setDark(false));
        try (GhosttyTerminal vt = new GhosttyTerminal(GhosttyNative.bindings(), new Size(40, 5, 9, 18), replies::writeBytes)) {
            vt.write("\033[?996n".getBytes(UTF_8));
            assertEquals("\033[?997;2n", replies.toString(UTF_8));
            replies.reset();

            SwingUtilities.invokeAndWait(() -> Theme.setDark(true));
            vt.applyTheme();
            assertEquals("", replies.toString(UTF_8));

            vt.write("\033[?2031h\033[?996n".getBytes(UTF_8));
            assertEquals("\033[?997;1n", replies.toString(UTF_8));
            replies.reset();
            vt.applyTheme();
            assertEquals("", replies.toString(UTF_8));

            SwingUtilities.invokeAndWait(() -> Theme.setDark(false));
            vt.applyTheme();
            assertEquals("\033[?997;2n", replies.toString(UTF_8));
            replies.reset();
            SwingUtilities.invokeAndWait(() -> Theme.setDark(true));
            vt.applyTheme();
            assertEquals("\033[?997;1n", replies.toString(UTF_8));
            replies.reset();

            vt.write("\033[?2031l".getBytes(UTF_8));
            SwingUtilities.invokeAndWait(() -> Theme.setDark(false));
            vt.applyTheme();
            assertEquals("", replies.toString(UTF_8));
        } finally {
            SwingUtilities.invokeAndWait(() -> Theme.setTheme(previous));
        }
    }

    @Test
    void encodesMouseReportsOnlyWhileTheProgramTracksThePointer() throws IOException {
        try (GhosttyTerminal vt = new GhosttyTerminal(GhosttyNative.bindings(), new Size(20, 4, 8, 16), bytes -> {
        })) {
            assertArrayEquals(new byte[0],
                    vt.mouse(MouseAction.PRESS, MouseButton.LEFT, 2, 3, false, false, false));

            vt.write("\033[?1000h\033[?1006h".getBytes(UTF_8));
            TerminalFrame frame = vt.frame();
            assertTrue(frame.mouse().tracking());
            assertTrue(frame.mouse().sgr());
            assertArrayEquals("\033[<0;3;4M".getBytes(UTF_8),
                    vt.mouse(MouseAction.PRESS, MouseButton.LEFT, 2, 3, false, false, false));
            assertArrayEquals("\033[<0;3;4m".getBytes(UTF_8),
                    vt.mouse(MouseAction.RELEASE, MouseButton.LEFT, 2, 3, false, false, false));
            assertArrayEquals("\033[<64;3;4M".getBytes(UTF_8), vt.wheel(-1, 2, 3, false, false, false));
            assertArrayEquals(new byte[0],
                    vt.mouse(MouseAction.MOTION, MouseButton.NONE, 2, 3, false, false, false));

            vt.write("\033[?1003h".getBytes(UTF_8));
            vt.frame();
            assertArrayEquals("\033[<35;3;4M".getBytes(UTF_8),
                    vt.mouse(MouseAction.MOTION, MouseButton.NONE, 2, 3, false, false, false));
        }
    }
}
