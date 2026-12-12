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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

import tuatha.de.danaan.terminal.GhosttyNative;
import tuatha.de.danaan.terminal.TerminalFrame;
import tuatha.de.danaan.terminal.TerminalSession;
import tuatha.de.danaan.terminal.TerminalSession.Key;
import tuatha.de.danaan.terminal.TerminalSession.Size;
import tuatha.de.danaan.terminal.TerminalSession.State;

class TerminalSessionTest {

    @TempDir
    Path directory;

    @Test
    void invalidWorkingDirectoryFailsWithoutStartingAnything() throws Exception {
        try (TerminalSession session = TerminalSession.open(directory.resolve("missing"), new Size(80, 24, 9, 18))) {
            session.termination().get(5, TimeUnit.SECONDS);
            assertEquals(State.FAILED, session.state());
            assertTrue(session.error().contains("missing"));
        }
    }

    @Test
    @Timeout(60)
    @EnabledOnOs(OS.WINDOWS)
    @EnabledIfSystemProperty(named = "danaan.test.terminal", matches = "true")
    void runsShellInRequestedDirectoryWithLiveInputOutputAndResize() throws Exception {
        assumeTrue(GhosttyNative.supported());
        Path cwd = Files.createDirectory(directory.resolve("Danaan 端末 project"));
        try (TerminalSession session = TerminalSession.open(cwd, new Size(120, 24, 9, 18))) {
            await(session, () -> session.state() == State.RUNNING);
            command(session, "echo DANAAN_INPUT");
            await(session, () -> screen(session).contains("DANAAN_INPUT"));
            await(session, () -> cwd.equals(session.workingDirectory()));

            session.resize(new Size(113, 31, 9, 18));
            await(session, () -> session.frame().columns() == 113 && session.frame().rows() == 31);
            command(session, "powershell.exe -NoProfile -Command \"'DANAAN_SIZE=' + [Console]::WindowWidth + 'x' + [Console]::WindowHeight\"");
            await(session, () -> screen(session).contains("DANAAN_SIZE=113x31"));

            command(session, "exit 7");
            session.termination().get(5, TimeUnit.SECONDS);
            assertEquals(State.EXITED, session.state(), session.error());
            assertEquals(7, session.exitCode());
        }
    }

    @Test
    @Timeout(60)
    @EnabledOnOs(OS.WINDOWS)
    @EnabledIfSystemProperty(named = "danaan.test.terminal", matches = "true")
    void forwardsDesktopNotificationRequestsFromPrograms() throws Exception {
        assumeTrue(GhosttyNative.supported());
        Path script = directory.resolve("notify.ps1");
        Files.writeString(script,
                "[Console]::Write([char]27 + ']777;notify;OpenCode;Session done' + [char]7)\r\n");
        List<String> notifications = new CopyOnWriteArrayList<>();
        try (TerminalSession session = TerminalSession.open(directory, new Size(80, 24, 9, 18))) {
            session.onNotification((title, body) -> notifications.add(title + "|" + body));
            await(session, () -> session.state() == State.RUNNING);
            command(session, "powershell.exe -NoProfile -ExecutionPolicy Bypass -File \""
                    + script.toString().replace('\\', '/') + "\"");
            await(session, () -> !notifications.isEmpty());
            assertEquals(List.of("OpenCode|Session done"), notifications);
        }
    }

    @Test
    @Timeout(60)
    @EnabledOnOs(OS.WINDOWS)
    @EnabledIfSystemProperty(named = "danaan.test.terminal", matches = "true")
    void closingSessionTerminatesItsShell() throws Exception {
        assumeTrue(GhosttyNative.supported());
        Set<Long> children = ProcessHandle.current().children().map(ProcessHandle::pid).collect(Collectors.toSet());
        try (TerminalSession session = TerminalSession.open(directory, new Size(80, 24, 9, 18))) {
            await(session, () -> session.state() == State.RUNNING);
            ProcessHandle shell = ProcessHandle.current().children()
                    .filter(child -> !children.contains(child.pid()))
                    .filter(child -> {
                        String command = child.info().command().orElse("").toLowerCase(Locale.ROOT);
                        return command.endsWith("\\nu.exe") || command.endsWith("\\cmd.exe");
                    })
                    .findFirst().orElseThrow();
            session.close();
            session.termination().get(5, TimeUnit.SECONDS);
            assertEquals(State.CLOSED, session.state());
            assertFalse(shell.isAlive());
        }
    }

    private static void command(TerminalSession session, String command) {
        session.text(command);
        session.key(Key.ENTER, false, false, false);
    }

    private static String screen(TerminalSession session) {
        StringBuilder text = new StringBuilder();
        TerminalFrame frame = session.frame();
        if (frame != null) {
            for (int i = 0; i < frame.cells().size(); i++) {
                TerminalFrame.Cell cell = frame.cells().get(i);
                if (i != 0 && i % frame.columns() == 0) {
                    text.append('\n');
                }
                if (cell.width() != 0) {
                    text.append(cell.text().isEmpty() ? " " : cell.text());
                }
            }
        }
        return text.toString();
    }

    private static void await(TerminalSession session, BooleanSupplier condition) throws InterruptedException {
        long timeout = System.nanoTime() + TimeUnit.SECONDS.toNanos(35);
        while (!condition.getAsBoolean()) {
            if (session.state() == State.FAILED || session.state() == State.EXITED || System.nanoTime() >= timeout) {
                fail("Terminal state: " + session.state() + ", error: " + session.error() + "\n" + screen(session));
            }
            Thread.sleep(20);
        }
    }
}
