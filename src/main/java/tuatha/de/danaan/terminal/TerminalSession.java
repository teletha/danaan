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

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.pty4j.PtyProcess;
import com.pty4j.PtyProcessBuilder;
import com.pty4j.WinSize;

import kiss.Disposable;
import kiss.I;
import tuatha.de.danaan.setting.NushellSettings;

/** A local shell in a PTY. All native terminal state belongs to one worker, never the Swing EDT. */
public final class TerminalSession implements AutoCloseable {

    public enum State {
        STARTING, RUNNING, EXITED, FAILED, CLOSED
    }

    public enum Key {
        ENTER, TAB, BACKSPACE, ESCAPE, UP, DOWN, LEFT, RIGHT, HOME, END, INSERT, DELETE,
        PAGE_UP, PAGE_DOWN, F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12
    }

    public enum MouseButton {
        LEFT, MIDDLE, RIGHT, NONE
    }

    public enum MouseAction {
        PRESS, RELEASE, MOTION
    }

    public record Size(int columns, int rows, int cellWidth, int cellHeight) {
        public Size {
            if (columns < 1 || rows < 1 || cellWidth < 1 || cellHeight < 1) {
                throw new IllegalArgumentException("Terminal dimensions must be positive");
            }
            columns = Math.min(columns, 512);
            rows = Math.min(rows, 256);
        }
    }

    private interface Event {
    }

    private enum Signal implements Event {
        RESIZE, THEME, EOF, CLOSE
    }

    private record Output(byte[] bytes) implements Event {
    }

    private record Text(String text, boolean paste) implements Event {
    }

    private record Focus(boolean gained) implements Event {
    }

    private record Keystroke(Key key, boolean shift, boolean alt, boolean control) implements Event {
    }

    private record Scroll(int rows) implements Event {
    }

    private record Pointer(MouseAction action, MouseButton button, int column, int row, boolean shift,
            boolean alt, boolean control) implements Event {
    }

    private record Wheel(int rows, int column, int row, boolean shift, boolean alt, boolean control) implements Event {
    }

    private record PipeError(IOException cause) implements Event {
    }

    private static final long FRAME_INTERVAL = TimeUnit.MILLISECONDS.toNanos(25);

    private static final int CONSOLE_CLOSE_GRACE = 500;

    /** OSC framing bytes and the largest command accepted before it is treated as noise. */
    private static final int ESCAPE = 0x1B;

    private static final int BELL = 0x07;

    private static final int OSC_LIMIT = 64 * 1024;

    private final Path directory;
    private final AtomicReference<Size> requestedSize;
    private final AtomicBoolean resizeQueued = new AtomicBoolean();
    private final AtomicBoolean themeQueued = new AtomicBoolean();
    private final AtomicBoolean closed = new AtomicBoolean();
    private final BlockingQueue<Event> events = new LinkedBlockingQueue<>();
    /** Bound outstanding shell output without blocking or starving user input on the EDT. */
    private final Semaphore outputSlots = new Semaphore(32);
    private final BlockingQueue<byte[]> input = new ArrayBlockingQueue<>(256);
    private final CompletableFuture<Void> termination = new CompletableFuture<>();

    /** The working directory reported by the shell's OSC 7 or OSC 9;9 sequence. */
    private volatile Path workingDirectory;

    private volatile Consumer<Path> directoryListener = path -> {
    };

    /** Receives desktop notification requests from the terminal (OSC 9 and OSC 777). */
    private volatile BiConsumer<String, String> notificationListener = (title, body) -> {
    };

    /** Incremental OSC parser state for {@link #scanDirectory}. */
    private final ByteArrayOutputStream command = new ByteArrayOutputStream();

    private int oscState;

    private volatile boolean stopping;
    private volatile State state = State.STARTING;
    private volatile TerminalFrame frame;
    private volatile String error;
    private volatile int exitCode;
    /** The process identity captured when the shell starts, before its PID can be reused. */
    private volatile ProcessHandle shellProcess;

    private TerminalSession(Path directory, Size size) {
        this.directory = Objects.requireNonNull(directory);
        this.workingDirectory = this.directory.toAbsolutePath().normalize();
        this.requestedSize = new AtomicReference<>(Objects.requireNonNull(size));
    }

    /** Starts preparation asynchronously; no filesystem, download, or shell work is done here. */
    public static TerminalSession open(Path directory, Size size) {
        TerminalSession session = new TerminalSession(directory, size);
        start("danaan-terminal", session::run);
        return session;
    }

    /** Receives each new working directory the shell reports, so a tab caption can follow it. */
    public void onDirectoryChange(Consumer<Path> listener) {
        directoryListener = listener == null ? path -> {
        } : listener;
    }

    /** Receives notifications requested by programs in the terminal, e.g. OpenCode. */
    public void onNotification(BiConsumer<String, String> listener) {
        notificationListener = listener == null ? (title, body) -> {
        } : listener;
    }

    /** The latest working directory reported by the shell. */
    public Path workingDirectory() {
        return workingDirectory;
    }

    /**
     * Whether a descendant of the shell runs the named program, e.g. {@code "opencode"}. This is a
     * process-tree lookup: the pseudo console does not expose the foreground process directly.
     */
    public boolean isRunning(String command) {
        ProcessHandle shell = shellProcess;
        if (shell == null || !shell.isAlive() || command == null || command.isBlank()) {
            return false;
        }
        String needle = command.toLowerCase(Locale.ROOT);
        return shell.descendants().anyMatch(child -> {
            if (!child.isAlive()) {
                return false;
            }
            if (child.info().command().map(path -> path.toLowerCase(Locale.ROOT).contains(needle)).orElse(false)) {
                return true;
            }
            return child.info().commandLine().map(line -> line.toLowerCase(Locale.ROOT).contains(needle)).orElse(false);
        });
    }

    /** Force-stops the shell's running descendants and keeps the shell open. Call off the EDT. */
    public boolean killProcesses() {
        try {
            return state() != State.RUNNING || terminateProcesses(descendants());
        } catch (RuntimeException e) {
            I.warn("danaan", e);
            return false;
        }
    }

    private List<ProcessHandle> descendants() {
        ProcessHandle shell = shellProcess;
        return shell == null || !shell.isAlive() ? List.of() : shell.descendants().toList();
    }

    private static boolean terminateProcesses(List<ProcessHandle> processes) {
        try {
            List<CompletableFuture<ProcessHandle>> exits = new ArrayList<>();
            boolean allRequested = true;
            for (ProcessHandle child : processes) {
                if (child.destroyForcibly()) {
                    exits.add(child.onExit());
                } else if (child.isAlive()) {
                    allRequested = false;
                }
            }
            CompletableFuture.allOf(exits.toArray(CompletableFuture[]::new)).get(750, TimeUnit.MILLISECONDS);
            return allRequested;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (ExecutionException | TimeoutException | RuntimeException e) {
            I.warn("danaan", e);
        }
        return false;
    }

    public State state() {
        return closed.get() ? State.CLOSED : state;
    }

    public TerminalFrame frame() {
        return frame;
    }

    public String error() {
        return error;
    }

    public int exitCode() {
        return exitCode;
    }

    public CompletableFuture<Void> termination() {
        return termination.copy();
    }

    public void resize(Size size) {
        Size previous = requestedSize.getAndSet(Objects.requireNonNull(size));
        if (!size.equals(previous) && state() == State.RUNNING && resizeQueued.compareAndSet(false, true)) {
            events.add(Signal.RESIZE);
        }
    }

    /** Re-applies the active ToyBox palette to the running terminal, e.g. after a theme switch. */
    public void reloadTheme() {
        if (!closed.get() && (state() == State.STARTING || state() == State.RUNNING) && themeQueued.compareAndSet(false, true)) {
            events.add(Signal.THEME);
        }
    }

    /** Reports whether the window hosting this terminal has focus. */
    public void focus(boolean gained) {
        if (!closed.get() && state() != State.EXITED && state() != State.FAILED) {
            events.add(new Focus(gained));
        }
    }

    public void text(String text) {
        if (state() == State.RUNNING && !text.isEmpty()) {
            events.add(new Text(text, false));
        }
    }

    public void key(Key key, boolean shift, boolean alt, boolean control) {
        if (state() == State.RUNNING) {
            events.add(new Keystroke(key, shift, alt, control));
        }
    }

    public void paste(String text) {
        if (state() == State.RUNNING && !text.isEmpty()) {
            events.add(new Text(text, true));
        }
    }

    public void scroll(int rows) {
        if (state() == State.RUNNING && rows != 0) {
            events.add(new Scroll(rows));
        }
    }

    /** Reports a pointer event from the canvas; the encoder drops it when tracking is off. */
    public void mouse(MouseAction action, MouseButton button, int column, int row, boolean shift, boolean alt,
            boolean control) {
        if (state() == State.RUNNING) {
            events.add(new Pointer(action, button, column, row, shift, alt, control));
        }
    }

    /** Reports a wheel notch; a mouse-tracking program scrolls itself, otherwise the viewport does. */
    public void wheel(int rows, int column, int row, boolean shift, boolean alt, boolean control) {
        if (state() == State.RUNNING && rows != 0) {
            events.add(new Wheel(rows, column, row, shift, alt, control));
        }
    }

    @Override
    public void close() {
        if (closed.compareAndSet(false, true)) {
            events.add(Signal.CLOSE);
        }
    }

    private void run() {
        Disposable colorSubscription = null;
        try {
            if (closed.get()) {
                return;
            }
            Path cwd = directory.toAbsolutePath().normalize();
            if (!Files.isDirectory(cwd)) {
                throw new IOException("フォルダが見つかりません: " + cwd);
            }
            if (cwd.toString().startsWith("\\\\")) {
                throw new IOException("コマンドプロンプトはネットワークパスを作業フォルダにできません。");
            }
            GhosttyBindings bindings = GhosttyNative.bindings();
            if (closed.get()) {
                return;
            }
            Size size = requestedSize.get();
            Path nushell = locate("nu.exe");
            NushellSettings settings = nushell == null ? null : NushellSettings.get();
            NushellColors styling = settings != null && settings.customize.get() ? new NushellColors(settings) : null;
            if (styling != null) {
                colorSubscription = settings.observeColors().to(ignored -> reloadTheme());
            }
            try (GhosttyTerminal terminal = new GhosttyTerminal(bindings, size, this::send, this::notification, styling)) {
                if (!closed.get()) {
                    PtyProcess shell = startShell(cwd, size, nushell, styling);
                    try {
                        exitCode = runShell(terminal, shell, size);
                    } finally {
                        shellProcess = null;
                    }
                    state = State.EXITED;
                }
            }
        } catch (IOException | RuntimeException | LinkageError e) {
            failed(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            failed(e);
        } finally {
            if (colorSubscription != null) {
                colorSubscription.dispose();
            }
            events.clear();
            input.clear();
            termination.complete(null);
        }
    }

    private int runShell(GhosttyTerminal terminal, PtyProcess shell, Size size) throws IOException, InterruptedException {
        Thread reader = null;
        Thread writer = null;
        try {
            shellProcess = ProcessHandle.of(shell.pid()).filter(handle -> shell.isAlive()).orElse(null);
            reader = start("danaan-terminal-output", () -> readOutput(shell.getInputStream()));
            writer = start("danaan-terminal-input", () -> writeInput(shell.getOutputStream()));
            frame = terminal.frame();
            state = State.RUNNING;
            // A resize may have arrived while the library or PTY was opening.
            if (!size.equals(requestedSize.get()) && resizeQueued.compareAndSet(false, true)) {
                events.add(Signal.RESIZE);
            }
            return exchange(terminal, shell, size);
        } finally {
            stopping = true;
            if (writer != null) {
                writer.interrupt();
            }
            if (reader != null) {
                reader.interrupt();
            }
            closeShell(shell);
            if (reader != null) {
                reader.join(1000);
            }
            if (writer != null) {
                writer.join(200);
            }
        }
    }

    private void closeShell(PtyProcess shell) throws InterruptedException {
        CompletableFuture<Boolean> processesStopped;
        try {
            // Capture the tree before the shell exits. Give ConPTY time to close attached clients,
            // then terminate survivors, including children that opened a console of their own.
            List<ProcessHandle> children = descendants();
            processesStopped = children.isEmpty() ? CompletableFuture.completedFuture(true)
                    : CompletableFuture.supplyAsync(() -> terminateProcesses(children),
                            CompletableFuture.delayedExecutor(CONSOLE_CLOSE_GRACE, TimeUnit.MILLISECONDS));
        } finally {
            // The reader keeps draining the output pipe while pty4j closes the pseudo console.
            shell.destroyForcibly();
        }
        shell.waitFor(1, TimeUnit.SECONDS);
        if (!processesStopped.join()) {
            I.warn("danaan", "Some console processes could not be terminated: " + directory);
        }
    }

    private int exchange(GhosttyTerminal terminal, PtyProcess shell, Size size) throws IOException, InterruptedException {
        long rendered = System.nanoTime();
        boolean dirty = false;
        while (!closed.get()) {
            long untilFrame = dirty ? FRAME_INTERVAL - (System.nanoTime() - rendered) : Long.MAX_VALUE;
            if (untilFrame <= 0) {
                frame = terminal.frame();
                rendered = System.nanoTime();
                dirty = false;
                continue;
            }
            Event event = dirty ? events.poll(untilFrame, TimeUnit.NANOSECONDS) : events.take();
            if (event == Signal.CLOSE || closed.get()) {
                break;
            }
            if (event == Signal.EOF) {
                if (dirty) {
                    frame = terminal.frame();
                }
                if (!shell.waitFor(1, TimeUnit.SECONDS)) {
                    throw new IOException("シェルへの接続が切れました。");
                }
                return shell.exitValue();
            }
            if (event == Signal.RESIZE) {
                resizeQueued.set(false);
                Size next = requestedSize.get();
                if (!next.equals(size) && shell.isAlive()) {
                    if (size.columns() != next.columns() || size.rows() != next.rows()) {
                        shell.setWinSize(new WinSize(next.columns(), next.rows()));
                    }
                    terminal.resize(next);
                    size = next;
                    dirty = true;
                }
            } else if (event == Signal.THEME) {
                themeQueued.set(false);
                terminal.applyTheme();
                frame = terminal.frame();
                dirty = true;
            } else if (event instanceof Output output) {
                outputSlots.release();
                terminal.write(output.bytes());
                dirty = true;
            } else if (event instanceof Text text) {
                terminal.scrollToBottom();
                send(text.paste() ? terminal.paste(text.text()) : text.text().getBytes(StandardCharsets.UTF_8));
                dirty = true;
            } else if (event instanceof Focus focus) {
                terminal.focus(focus.gained());
            } else if (event instanceof Keystroke key) {
                terminal.scrollToBottom();
                send(terminal.key(key.key(), key.shift(), key.alt(), key.control()));
                dirty = true;
            } else if (event instanceof Scroll scroll) {
                terminal.scroll(scroll.rows());
                dirty = true;
            } else if (event instanceof Pointer pointer) {
                send(terminal.mouse(pointer.action(), pointer.button(), pointer.column(), pointer.row(),
                        pointer.shift(), pointer.alt(), pointer.control()));
            } else if (event instanceof Wheel wheel) {
                byte[] report = terminal.wheel(wheel.rows(), wheel.column(), wheel.row(), wheel.shift(),
                        wheel.alt(), wheel.control());
                if (report.length == 0) {
                    terminal.scroll(wheel.rows());
                    dirty = true;
                } else {
                    send(report);
                }
            } else if (event instanceof PipeError failure && shell.isAlive()) {
                throw failure.cause();
            }
        }
        return 0;
    }

    private static PtyProcess startShell(Path directory, Size size, Path nushell, NushellColors styling) throws IOException {
        // Prefer Nushell when it is on PATH, otherwise fall back to the system command prompt.
        String[] command;
        if (nushell != null) {
            command = styling == null ? new String[] {nushell.toString()} : styling.command(nushell);
        } else {
            // Launch cmd.exe by an absolute path, never look for an executable in the open folder.
            String systemRoot = System.getenv("SystemRoot");
            if (systemRoot == null || !Path.of(systemRoot).isAbsolute()) {
                throw new IOException("Windows のシステムフォルダを特定できません。");
            }
            Path shell = Path.of(systemRoot, "System32", "cmd.exe");
            // /d keeps cmd from running an AutoRun command registered for the user.
            command = new String[] {shell.toString(), "/d"};
        }
        return new PtyProcessBuilder(command)
                .setEnvironment(environment())
                .setDirectory(directory.toString())
                .setUseWinConPty(true)
                .setInitialColumns(size.columns())
                .setInitialRows(size.rows())
                .start();
    }

    /**
     * ConPTY is a full VT, but a shell launched from Explorer inherits no terminal hints. Without
     * them, tools which check TERM fall back to plain line output and stop updating progress lines
     * in place. Keep any value the parent already provided.
     */
    private static Map<String, String> environment() {
        Map<String, String> environment = new HashMap<>(System.getenv());
        environment.putIfAbsent("TERM", "xterm-256color");
        environment.putIfAbsent("COLORTERM", "truecolor");
        environment.putIfAbsent("TERM_PROGRAM", "ToyBox");
        // OpenTUI cannot recognize ToyBox as a notification-capable terminal on its own.
        // OSC 777 is the urxvt protocol this terminal forwards to a ToyBox toast.
        environment.putIfAbsent("OPENTUI_NOTIFICATION_PROTOCOL", "osc777");
        return environment;
    }

    /** Resolves an executable from absolute PATH entries so the browsed folder cannot supply one. */
    private static Path locate(String executable) {
        String path = System.getenv("PATH");
        if (path == null) {
            return null;
        }
        for (String entry : path.split(File.pathSeparator)) {
            if (entry.isBlank()) {
                continue;
            }
            try {
                Path folder = Path.of(entry);
                if (!folder.isAbsolute()) {
                    continue;
                }
                Path candidate = folder.resolve(executable);
                if (Files.isRegularFile(candidate)) {
                    return candidate.toAbsolutePath().normalize();
                }
            } catch (InvalidPathException e) {
                // A malformed PATH entry must not keep the terminal from opening.
            }
        }
        return null;
    }

    private void readOutput(InputStream pipe) {
        byte[] buffer = new byte[8192];
        try {
            int count;
            while ((count = pipe.read(buffer)) >= 0) {
                if (count != 0) {
                    scanDirectory(buffer, count);
                }
                if (count != 0 && !stopping) {
                    try {
                        outputSlots.acquire();
                        events.add(new Output(Arrays.copyOf(buffer, count)));
                    } catch (InterruptedException e) {
                        // Shutdown unblocks backpressure, but must still allow ConPTY to drain.
                    }
                }
            }
        } catch (IOException e) {
            events.add(new PipeError(e));
        } finally {
            events.add(Signal.EOF);
        }
    }

    /** Feeds output bytes to the OSC parser which tracks the shell's working directory. */
    private void scanDirectory(byte[] bytes, int length) {
        for (int i = 0; i < length; i++) {
            int value = bytes[i] & 0xFF;
            switch (oscState) {
            case 0 -> {
                if (value == ESCAPE) {
                    oscState = 1;
                }
            }
            case 1 -> {
                if (value == ']') {
                    command.reset();
                    oscState = 2;
                } else if (value != ESCAPE) {
                    oscState = 0;
                }
            }
            case 2 -> {
                if (value == BELL) {
                    finishDirectory();
                    oscState = 0;
                } else if (value == ESCAPE) {
                    oscState = 3;
                } else if (command.size() < OSC_LIMIT) {
                    command.write(value);
                }
            }
            case 3 -> {
                if (value == '\\') {
                    finishDirectory();
                    oscState = 0;
                } else if (value != ESCAPE) {
                    if (command.size() < OSC_LIMIT) {
                        command.write(ESCAPE);
                        command.write(value);
                    }
                    oscState = 2;
                }
            }
            default -> {
            }
            }
        }
    }

    private void finishDirectory() {
        String value = command.toString(StandardCharsets.UTF_8);
        command.reset();
        Path reported = parseDirectory(value);
        if (reported == null) {
            return;
        }
        Path normalized;
        try {
            normalized = reported.toAbsolutePath().normalize();
        } catch (RuntimeException e) {
            return;
        }
        if (!normalized.equals(workingDirectory)) {
            workingDirectory = normalized;
            directoryListener.accept(normalized);
        }
    }

    /**
     * Reads the directory from the two reports shells use: OSC 9;9 with a plain path (Windows
     * Terminal) and OSC 7 with a file URI (Nushell and most Unix shell integrations).
     */
    private static Path parseDirectory(String value) {
        try {
            if (value.startsWith("9;9;")) {
                return Path.of(unquote(value.substring(4)));
            }
            if (value.startsWith("7;")) {
                URI uri = URI.create(value.substring(2));
                String path = uri.getPath();
                if (path == null || path.isEmpty()) {
                    return null;
                }
                // file:///C:/... arrives as /C:/...
                if (path.length() >= 3 && path.charAt(0) == '/' && path.charAt(2) == ':' && Character.isLetter(path.charAt(1))) {
                    path = path.substring(1);
                }
                return Path.of(path);
            }
        } catch (RuntimeException e) {
            // Shell integration is advisory; a malformed report must not disturb the output.
        }
        return null;
    }

    private static String unquote(String value) {
        String text = value.trim();
        if (text.length() >= 2 && text.charAt(0) == '"' && text.charAt(text.length() - 1) == '"') {
            return text.substring(1, text.length() - 1);
        }
        return text;
    }

    /** Forwards a notification requested by a program; the listener must not block the parser. */
    private void notification(String title, String body) {
        I.info("danaan", "terminal notification received: " + title + " / " + body);
        try {
            notificationListener.accept(title, body);
        } catch (RuntimeException e) {
            I.warn("danaan", e);
        }
    }

    private void send(byte[] bytes) {
        if (bytes.length != 0 && !input.offer(bytes)) {
            throw new IllegalStateException("シェルへの入力が滞っています。");
        }
    }

    private void writeInput(OutputStream pipe) {
        try {
            while (!stopping) {
                pipe.write(input.take());
                pipe.flush();
            }
        } catch (IOException e) {
            events.add(new PipeError(e));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private void failed(Throwable cause) {
        if (!closed.get()) {
            I.warn("danaan", cause);
            error = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
            state = State.FAILED;
        }
    }

    private static Thread start(String name, Runnable action) {
        return Thread.ofPlatform().daemon().name(name).start(action);
    }
}
