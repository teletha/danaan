/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal.ui;

import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.IllegalComponentStateException;
import java.awt.Insets;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Toolkit;
import java.awt.Window;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ActionEvent;
import java.awt.event.InputEvent;
import java.awt.event.InputMethodEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.awt.font.TextHitInfo;
import java.awt.geom.Area;
import java.awt.image.BufferedImage;
import java.awt.im.InputMethodRequests;
import java.io.IOException;
import java.net.URI;
import java.nio.file.Path;
import java.text.AttributedCharacterIterator;
import java.text.AttributedCharacterIterator.Attribute;
import java.text.AttributedString;
import java.text.CharacterIterator;
import java.util.List;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.PopupMenuEvent;
import javax.swing.event.PopupMenuListener;

import kiss.Disposable;
import kiss.I;
import laevatain.action.ActionPresentation;
import laevatain.component.ARXToast;
import laevatain.preference.Theme;
import tuatha.de.danaan.setting.ConsoleSettings;
import tuatha.de.danaan.setting.NotificationSettings;
import tuatha.de.danaan.terminal.TerminalFrame;
import tuatha.de.danaan.terminal.TerminalSession;
import tuatha.de.danaan.util.Translations;

/** One shell session with its terminal canvas, ready to embed in a window or a tab. */
final class TerminalSurface extends JPanel {

    static final String KILL_PROCESSES_LABEL = "Force stop running processes";

    private static final KeyStroke KILL_SHORTCUT = KeyStroke.getKeyStroke("control Q");

    private static final int LINK_MODIFIER = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("mac")
            ? InputEvent.META_DOWN_MASK : InputEvent.CTRL_DOWN_MASK;

    /** Identical notices from several opencode TUIs are collapsed into one toast. */
    private static final long DUPLICATE_NOTIFICATION_WINDOW = 1000;

    /** The last delivery time of each title and body; only accessed on the event dispatch thread. */
    private static final Map<String, Long> RECENT_NOTIFICATIONS = new HashMap<>();

    /** Process-tree enumeration can block in Windows; serialize lookups across console tabs. */
    private static final Executor PROCESS_STATUS = Executors.newSingleThreadExecutor(
            Thread.ofVirtual().name("danaan-terminal-process-status").factory());

    private final Runnable themeListener = this::themeChanged;

    private final Path directory;
    private final JPanel body = new JPanel(new BorderLayout());
    private final JLabel message = new JLabel("ターミナルを準備しています…", JLabel.CENTER);
    private final TerminalCanvas canvas = new TerminalCanvas();
    private final JPanel footer = new JPanel();
    private final JLabel exitStatus = new JLabel();
    private final Timer poll;
    private TerminalSession session;
    private final List<CompletableFuture<Void>> sessionTerminations = new ArrayList<>();
    private final List<Disposable> settingsSubscriptions = new ArrayList<>();
    private final CompletableFuture<Void> closedAndTerminated = new CompletableFuture<>();
    private TerminalFrame lastFrame;
    private boolean closed;
    private boolean killingProcesses;
    private boolean exitControlsShown;
    private char pendingHighSurrogate;
    /** A program to run as soon as the shell is ready, e.g. opencode restored with its tab. */
    private String startupCommand;
    /** The directory the shell last reported, mirrored to the owning tab. */
    private volatile Path workingDirectory;
    private volatile Consumer<Path> directoryListener = path -> {
    };
    /** The window listening for focus changes, or null while this tab is detached. */
    private Window focusWindow;
    /** The last window which hosted this surface, kept as the toast owner after a tab switch. */
    private Window hostWindow;
    private final WindowFocusListener windowFocusListener = new WindowAdapter() {
        @Override
        public void windowGainedFocus(WindowEvent event) {
            updateTerminalFocus();
        }

        @Override
        public void windowLostFocus(WindowEvent event) {
            updateTerminalFocus();
        }
    };
    private boolean active = true;
    private boolean attached;
    private boolean windowFocused = true;
    private Boolean terminalFocused;
    /** Re-evaluates the focus report so OpenCode can be detected after it starts. */
    private final Timer focusPoll = new Timer(1000, event -> updateTerminalFocus());
    private boolean processStatusPending;
    private boolean openCodeRunning;
    private Consumer<Boolean> openCodeStatus;
    /** Reveals this terminal or the session named by a clicked notification. */
    private Consumer<String> activation = title -> {
    };
    /** Receives the title of an opencode session notification so its tab can flag it unread. */
    private Consumer<String> unreadListener = title -> {
    };

    TerminalSurface(Path directory) {
        this.directory = directory.toAbsolutePath().normalize();
        workingDirectory = this.directory;
        setLayout(new BorderLayout());
        setBackground(Theme.BACKGROUND);
        body.setBackground(Theme.BACKGROUND);
        message.setForeground(Theme.MUTED);
        body.add(message, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);
        bindKillShortcut(this, this::killProcesses);
        poll = new Timer(40, event -> refresh());
        ConsoleSettings console = ConsoleSettings.get();
        settingsSubscriptions.add(console.fontFamily.observe()
                .to(ignored -> SwingUtilities.invokeLater(this::applyConsoleFont)));
        settingsSubscriptions.add(console.fontSize.observe()
                .to(ignored -> SwingUtilities.invokeLater(this::applyConsoleFont)));
        settingsSubscriptions.add(console.backgroundImageLight.observe()
                .to(ignored -> SwingUtilities.invokeLater(canvas::reloadBackground)));
        settingsSubscriptions.add(console.backgroundImageDark.observe()
                .to(ignored -> SwingUtilities.invokeLater(canvas::reloadBackground)));
        settingsSubscriptions.add(console.backgroundOpacityLight.observe()
                .to(ignored -> SwingUtilities.invokeLater(canvas::applyBackgroundOpacity)));
        settingsSubscriptions.add(console.backgroundOpacityDark.observe()
                .to(ignored -> SwingUtilities.invokeLater(canvas::applyBackgroundOpacity)));
        settingsSubscriptions.add(console.backgroundFitLight.observe()
                .to(ignored -> SwingUtilities.invokeLater(canvas::applyBackgroundFit)));
        settingsSubscriptions.add(console.backgroundFitDark.observe()
                .to(ignored -> SwingUtilities.invokeLater(canvas::applyBackgroundFit)));
        settingsSubscriptions.add(console.backgroundPositionLight.observe()
                .to(ignored -> SwingUtilities.invokeLater(canvas::applyBackgroundPosition)));
        settingsSubscriptions.add(console.backgroundPositionDark.observe()
                .to(ignored -> SwingUtilities.invokeLater(canvas::applyBackgroundPosition)));
        Theme.onChange(themeListener);
        startSession();
        focusPoll.start();
    }

    /** The folder the shell was started in. */
    Path directory() {
        return directory;
    }

    /**
     * Runs the frame poll only while this surface is the visible console. The shell keeps running
     * in the background; its latest frame is picked up when the tab is selected again.
     */
    void setActive(boolean active) {
        this.active = active;
        if (active) {
            TerminalSession current = session;
            if (!closed && current != null) {
                if (current.state() == TerminalSession.State.RUNNING
                        || current.state() == TerminalSession.State.STARTING) {
                    if (!poll.isRunning()) {
                        poll.start();
                    }
                } else {
                    // The shell ended or failed while this tab was hidden; show that state once.
                    refresh();
                }
            }
            // A font change while the tab was hidden could not resize the pty yet.
            resizeSession();
            focusTerminal();
        } else {
            poll.stop();
        }
        updateTerminalFocus();
    }

    @Override
    public void addNotify() {
        super.addNotify();
        Window window = SwingUtilities.getWindowAncestor(this);
        if (window == null || window == focusWindow) {
            return;
        }
        if (focusWindow != null) {
            focusWindow.removeWindowFocusListener(windowFocusListener);
        }
        focusWindow = window;
        hostWindow = window;
        windowFocused = window.isFocused();
        attached = true;
        window.addWindowFocusListener(windowFocusListener);
        terminalFocused = null;
        updateTerminalFocus();
    }

    @Override
    public void removeNotify() {
        if (focusWindow != null) {
            focusWindow.removeWindowFocusListener(windowFocusListener);
            focusWindow = null;
        }
        attached = false;
        terminalFocused = null;
        updateTerminalFocus();
        super.removeNotify();
    }

    /**
     * Tells the running program whether this terminal is visible and focused. Programs such as
     * OpenCode use it to decide whether a notification should interrupt the user.
     */
    private void updateTerminalFocus() {
        if (openCodeStatus == null && active && attached && windowFocused && NotificationSettings.get().always.get()) {
            pollOpenCode();
        }
        reportTerminalFocus();
    }

    private void reportTerminalFocus() {
        boolean focused = active && attached && windowFocused;
        TerminalSession current = session;
        if (focused && NotificationSettings.get().always.get() && current != null && openCodeRunning) {
            // OpenCode suppresses its own notifications while the terminal reports focus.
            // Report blur so its notification still reaches the ToyBox toast.
            focused = false;
        }
        if (Objects.equals(terminalFocused, focused)) {
            return;
        }
        I.info("danaan", "terminal focus report: " + (focused ? "focused" : "blurred"));
        terminalFocused = focused;
        if (current != null) {
            current.focus(focused);
        }
    }

    void onOpenCodeStatus(Consumer<Boolean> listener) {
        openCodeStatus = listener;
    }

    /** Requests at most one lookup at a time and applies it only to the shell it sampled. */
    void pollOpenCode() {
        if (closed || processStatusPending) {
            return;
        }
        TerminalSession current = session;
        if (current == null) {
            if (openCodeStatus != null) {
                openCodeStatus.accept(false);
            }
            return;
        }
        processStatusPending = true;
        PROCESS_STATUS.execute(() -> {
            Boolean running = readOpenCodeStatus(current);
            SwingUtilities.invokeLater(() -> {
                processStatusPending = false;
                if (!closed && session == current && running != null) {
                    openCodeRunning = running;
                    reportTerminalFocus();
                    if (openCodeStatus != null) {
                        openCodeStatus.accept(running);
                    }
                }
            });
        });
    }

    private static Boolean readOpenCodeStatus(TerminalSession session) {
        try {
            return session.isRunning("opencode");
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Sets what clicking a notification should reveal; the default just brings this window forward. */
    void onActivate(Consumer<String> action) {
        activation = action == null ? title -> {
        } : action;
    }

    /** Receives the title of each opencode session notification, including an empty one. */
    void onUnread(Consumer<String> listener) {
        unreadListener = listener == null ? title -> {
        } : listener;
    }

    /** Brings this terminal's window forward and reveals the session named by the notification. */
    private void activate(String title) {
        Window window = hostWindow;
        if (window != null) {
            try {
                window.toFront();
                window.requestFocus();
            } catch (RuntimeException e) {
                // The terminal window may have been disposed while its toast was still visible.
            }
        }
        try {
            activation.accept(title);
        } catch (RuntimeException e) {
            I.warn("danaan", e);
        }
        focusTerminal();
    }

    /** Gives the terminal the keyboard focus, e.g. after its tab or window was opened. */
    void focusTerminal() {
        SwingUtilities.invokeLater(() -> {
            if (isShowing()) {
                canvas.requestFocusInWindow();
            }
        });
    }

    /** Whether a descendant of this console's shell runs the named program. */
    boolean isRunning(String command) {
        TerminalSession current = session;
        return current != null && current.isRunning(command);
    }

    static void bindKillShortcut(JComponent component, Runnable handler) {
        component.getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KILL_SHORTCUT, KILL_PROCESSES_LABEL);
        component.getActionMap().put(KILL_PROCESSES_LABEL, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent event) {
                handler.run();
            }
        });
    }

    static String killShortcutText() {
        return ActionPresentation.keyText(KILL_SHORTCUT);
    }

    boolean canKillProcesses() {
        return !killingProcesses && session != null && session.state() == TerminalSession.State.RUNNING;
    }

    void killProcesses() {
        if (!canKillProcesses()) {
            return;
        }
        TerminalSession current = session;
        killingProcesses = true;
        Thread.ofVirtual().name("danaan-console-kill").start(() -> {
            boolean stopped = current.killProcesses();
            SwingUtilities.invokeLater(() -> {
                killingProcesses = false;
                if (!stopped && session == current && hostWindow != null) {
                    new ARXToast(SwingUtilities.getRootPane(hostWindow)).show(ARXToast.Severity.WARNING,
                            Translations.text("Could not stop all console processes."));
                }
            });
        });
    }

    /** Queues a command which is sent once the shell reports that it is running. */
    void startProgram(String command) {
        if (command != null && !command.isBlank()) {
            startupCommand = command;
        }
    }

    /** Follows the shell's working directory so the owning console tab can update its caption. */
    void onDirectoryChange(Consumer<Path> listener) {
        Consumer<Path> chosen = listener == null ? path -> {
        } : listener;
        directoryListener = chosen;
        Path current = workingDirectory;
        if (current != null) {
            SwingUtilities.invokeLater(() -> chosen.accept(current));
        }
    }

    private void directoryChanged(Path path) {
        workingDirectory = path;
        Consumer<Path> listener = directoryListener;
        SwingUtilities.invokeLater(() -> listener.accept(path));
    }

    /** Pushes the new palette into the native terminal after a light/dark or theme switch. */
    private void themeChanged() {
        TerminalSession current = session;
        if (current != null) {
            current.reloadTheme();
        }
        canvas.reloadBackground();
        canvas.applyBackgroundOpacity();
        canvas.applyBackgroundFit();
        canvas.applyBackgroundPosition();
        repaint();
    }

    /** Rebuilds the canvas font and resizes the pty after a console font setting changed. */
    private void applyConsoleFont() {
        if (closed) {
            return;
        }
        canvas.applyFont();
        resizeSession();
    }

    /** libghostty preparation is asynchronous inside open(), so retain its handle immediately. */
    private void startSession() {
        if (closed) return;
        poll.stop();
        lastFrame = null;
        exitControlsShown = false;
        pendingHighSurrogate = 0;
        canvas.clearComposition();
        canvas.clearSelection();
        body.removeAll();
        message.setText("ターミナルを準備しています…");
        body.add(message, BorderLayout.CENTER);
        body.revalidate();
        FontMetrics metrics = canvas.getFontMetrics(canvas.getFont());
        Insets insets = canvas.getInsets();
        int width = canvas.getWidth() > 0 ? canvas.getWidth() : 884;
        int height = canvas.getHeight() > 0 ? canvas.getHeight() : 540;
        TerminalSession.Size size = sizeFor(width, height, insets,
                metrics.charWidth('M'), metrics.getHeight());
        try {
            openCodeRunning = false;
            session = TerminalSession.open(directory, size);
            session.onDirectoryChange(this::directoryChanged);
            session.onNotification(this::notification);
            sessionTerminations.add(session.termination());
            workingDirectory = directory;
            terminalFocused = null;
            updateTerminalFocus();
            SwingUtilities.invokeLater(() -> directoryListener.accept(directory));
            poll.start();
        } catch (RuntimeException error) {
            session = null;
            showFailure(error.getMessage());
        }
    }

    private static TerminalSession.Size sizeFor(int width, int height, Insets insets, int cellWidth, int cellHeight) {
        int cw = Math.max(1, cellWidth), ch = Math.max(1, cellHeight);
        int availableWidth = Math.max(cw * 2, width - insets.left - insets.right);
        int availableHeight = Math.max(ch * 2, height - insets.top - insets.bottom);
        return new TerminalSession.Size(Math.max(2, Math.min(500, availableWidth / cw)),
                Math.max(2, Math.min(300, availableHeight / ch)), cw, ch);
    }

    private void showFailure(String detail) {
        JPanel failure = new JPanel(new BorderLayout(8, 12));
        failure.setBorder(BorderFactory.createEmptyBorder(28, 32, 28, 32));
        failure.setBackground(Theme.SURFACE);
        JLabel label = new JLabel("<html><div style='text-align:center;width:520px'>"
                + "ターミナルを起動できませんでした。<br><br>" + escape(detail == null ? "原因を特定できませんでした。" : detail)
                + "</div></html>", JLabel.CENTER);
        label.setForeground(Theme.TEXT);
        javax.swing.JButton retry = new javax.swing.JButton("再試行");
        retry.addActionListener(event -> startSession());
        JPanel buttons = new JPanel();
        buttons.setOpaque(false);
        buttons.add(retry);
        failure.add(label, BorderLayout.CENTER);
        failure.add(buttons, BorderLayout.SOUTH);
        body.removeAll();
        body.add(failure);
        body.revalidate();
        body.repaint();
    }

    private static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private void refresh() {
        TerminalSession current = session;
        if (current == null) return;
        if (startupCommand != null && current.state() == TerminalSession.State.RUNNING) {
            String command = startupCommand;
            startupCommand = null;
            current.text(command);
            current.key(TerminalSession.Key.ENTER, false, false, false);
        }
        TerminalSession.State state = current.state();
        TerminalFrame frame = current.frame();
        if (frame != null && frame != lastFrame) {
            lastFrame = frame;
                if (body.getComponent(0) != canvas) {
                    body.removeAll();
                    body.add(canvas, BorderLayout.CENTER);
                    body.revalidate();
                    body.repaint();
                    SwingUtilities.invokeLater(canvas::requestFocusInWindow);
                }
            canvas.setFrame(frame);
        }
        if (state == TerminalSession.State.FAILED) {
            poll.stop();
            session = null;
            current.close();
            showFailure(current.error());
        } else if (state == TerminalSession.State.EXITED && !exitControlsShown) {
            poll.stop();
            exitControlsShown = true;
            exitStatus.setText("シェルは終了しました（終了コード " + current.exitCode() + "）");
            javax.swing.JButton restart = new javax.swing.JButton("シェルを再起動");
            restart.addActionListener(event -> {
                current.close();
                session = null;
                startSession();
            });
            footer.removeAll();
            footer.setBackground(Theme.SURFACE);
            exitStatus.setForeground(Theme.TEXT);
            footer.add(exitStatus);
            footer.add(restart);
            body.add(footer, BorderLayout.SOUTH);
            body.revalidate();
        }
    }

    /** Shows a notification requested by a program in this terminal as a ToyBox toast. */
    private void notification(String title, String body) {
        SwingUtilities.invokeLater(() -> showNotification(title, body));
    }

    private void showNotification(String title, String body) {
        NotificationSettings settings = NotificationSettings.get();
        if (closed || !settings.terminal.get()) {
            I.info("danaan", "terminal notification skipped: disabled");
            return;
        }
        String safeTitle = notificationText(title, 80);
        String safeBody = notificationText(body, 240);
        if (safeTitle.isEmpty() && safeBody.isEmpty()) {
            I.info("danaan", "terminal notification skipped: empty");
            return;
        }
        Component owner = hostWindow != null ? SwingUtilities.getRootPane(hostWindow) : null;
        if (owner == null) {
            owner = SwingUtilities.getRootPane(this);
        }
        if (owner == null) {
            I.info("danaan", "terminal notification skipped: no root pane");
            return;
        }
        String message = notificationMessage(safeBody);
        ARXToast.Severity severity = severity(safeTitle, safeBody);
        // Terminal notices stay twice as long as the other toast defaults.
        int timeout = Math.max(0, settings.timeoutSeconds.get() * 2000);
        boolean sessionMessage = isSessionStatus(safeBody) || severity == ARXToast.Severity.ERROR;
        String lookupTitle = sessionMessage && title != null ? title.trim() : "";
        if (sessionMessage) {
            try {
                unreadListener.accept(lookupTitle);
            } catch (RuntimeException e) {
                I.warn("danaan", e);
            }
        }
        if (duplicateNotification(safeTitle, safeBody)) {
            I.info("danaan", "terminal notification skipped: duplicate");
            return;
        }
        ARXToast toast = new ARXToast(owner).onClick(() -> activate(lookupTitle)).timeout(timeout);
        if (message.isEmpty()) {
            toast.show(severity, safeTitle, "");
        } else if (safeTitle.isEmpty()) {
            toast.show(severity, message);
        } else {
            toast.show(severity, safeTitle, message);
        }
    }

    /** Whether another opencode TUI delivered the same notice moments ago. */
    private static boolean duplicateNotification(String title, String body) {
        long now = System.currentTimeMillis();
        RECENT_NOTIFICATIONS.entrySet().removeIf(entry -> now - entry.getValue() >= DUPLICATE_NOTIFICATION_WINDOW);
        // opencode TUIs without the session in their state fall back to a generic title, so the
        // fixed status bodies identify the same completion across terminals.
        String key = isSessionStatus(body) ? body : title + '\n' + body;
        Long delivered = RECENT_NOTIFICATIONS.get(key);
        if (delivered != null && now - delivered < DUPLICATE_NOTIFICATION_WINDOW) {
            return true;
        }
        RECENT_NOTIFICATIONS.put(key, now);
        return false;
    }

    private static boolean isSessionStatus(String body) {
        return "Session done".equals(body) || "Permission needs input".equals(body)
                || "Input needs response".equals(body);
    }

    /** Localizes the fixed status messages emitted by OpenCode's notification plugin. */
    private static String notificationMessage(String message) {
        return switch (message) {
        case "Session done" -> Translations.text("Session done");
        case "Permission needs input" -> Translations.text("Permission needs input");
        case "Input needs response" -> Translations.text("Input needs response");
        default -> message;
        };
    }

    /** Keeps notification text single-line and prevents it from being rendered as HTML. */
    private static String notificationText(String text, int limit) {
        if (text == null) {
            return "";
        }
        String clean = text.replaceAll("[\\p{Cntrl}\\p{Cf}]", " ").replaceAll("\\s+", " ").trim();
        // ARXToast renders a leading <html> as markup; keep terminal notifications plain text.
        if (clean.regionMatches(true, 0, "<html>", 0, 6)) {
            clean = "\u200B" + clean;
        }
        return clean.codePoints().limit(limit)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private static ARXToast.Severity severity(String title, String body) {
        String text = (title + " " + body).toLowerCase(Locale.ROOT);
        if (text.contains("fail") || text.contains("error")) {
            return ARXToast.Severity.ERROR;
        }
        if (text.contains("permission") || text.contains("needs input") || text.contains("needs response")) {
            return ARXToast.Severity.WARNING;
        }
        return ARXToast.Severity.INFO;
    }

    private void resizeSession() {
        if (session == null) return;
        int width = canvas.getWidth(), height = canvas.getHeight();
        if (width <= 0 || height <= 0) return;
        FontMetrics metrics = canvas.getFontMetrics(canvas.getFont());
        session.resize(sizeFor(width, height, canvas.getInsets(), metrics.charWidth('M'), metrics.getHeight()));
    }

    /** Stops the shell and the frame poll; sessions already closed are not touched again. */
    void close() {
        if (closed) return;
        closed = true;
        startupCommand = null;
        focusPoll.stop();
        if (focusWindow != null) {
            focusWindow.removeWindowFocusListener(windowFocusListener);
            focusWindow = null;
        }
        hostWindow = null;
        attached = false;
        Theme.removeOnChange(themeListener);
        for (Disposable subscription : settingsSubscriptions) {
            subscription.dispose();
        }
        settingsSubscriptions.clear();
        poll.stop();
        if (session != null) {
            session.close();
            session = null;
        }
        CompletableFuture<?>[] pending = sessionTerminations.toArray(CompletableFuture[]::new);
        CompletableFuture.allOf(pending).whenComplete((ignored, error) -> closedAndTerminated.complete(null));
    }

    /** Completes when every shell started by this surface has terminated. */
    CompletableFuture<Void> termination() {
        return closedAndTerminated;
    }

    private final class TerminalCanvas extends JComponent {
        /** The largest edge kept for the terminal picture, enough even for a 4K canvas. */
        private static final int BACKGROUND_MAX_EDGE = 3840;
        /** How much of each cell background covers the picture; the rest lets it show through. */
        private float cellBackgroundAlpha;
        private Font terminalFont;
        private Font boldFont;
        private Font italicFont;
        private Font boldItalicFont;
        /** Fallback faces for glyphs such as Nerd Font icons which the primary face lacks. */
        private final Map<String, Font> fallbackFonts = new HashMap<>();
        private final InputMethodRequests inputRequests = new TerminalInputRequests();
        private final JMenuItem copyItem = new JMenuItem(Translations.text("Copy"));
        private final JMenuItem selectAllItem = new JMenuItem(Translations.text("Select all"));
        private final JMenuItem pasteItem = new JMenuItem(Translations.text("Paste"));
        private final JMenuItem killItem = new JMenuItem(Translations.text(KILL_PROCESSES_LABEL));
        private final JPopupMenu contextMenu = new JPopupMenu();
        /** The IME preedit, drawn at the terminal cursor until it is committed. */
        private String composition = "";
        private TerminalFrame frame;
        /** The fixed end of a text selection and the moving end, in grid cells. */
        private Point selectionAnchor;
        private Point selectionCaret;
        private boolean selecting;
        private boolean selectionDragged;
        private boolean menuShown;
        private boolean linkGesture;
        private URI pressedLink;
        /** The button held for drag reports; AWT reports NOBUTTON on drag itself. */
        private TerminalSession.MouseButton pressedButton = TerminalSession.MouseButton.NONE;
        /** The last visible caret, so composition still lands correctly when the cursor blinks off. */
        private int lastCursorColumn;
        private int lastCursorRow;
        private boolean hasCursorPosition;
        /** The terminal background image, or null when the setting is blank or unreadable. */
        private BufferedImage backgroundImage;
        private String backgroundSource;
        /** How the picture is placed on the canvas. */
        private ConsoleSettings.Fit backgroundFit = ConsoleSettings.Fit.COVER;
        /** Where the covered picture is anchored. */
        private ConsoleSettings.Position backgroundPosition = ConsoleSettings.Position.CENTER;
        /** The picture already fitted to the canvas; rebuilt when the size, fit or position changes. */
        private BufferedImage fittedBackground;
        private int fittedWidth;
        private int fittedHeight;

        TerminalCanvas() {
            applyFont();
            reloadBackground();
            applyBackgroundOpacity();
            applyBackgroundFit();
            applyBackgroundPosition();
            setFocusable(true);
            setFocusTraversalKeysEnabled(false);
            setBackground(Theme.BACKGROUND);
            // An opaque canvas lets Java2D use LCD subpixel antialiasing; the logical monospaced
            // face is a thin serif which otherwise looks washed out on the dark terminal.
            setOpaque(true);
            enableInputMethods(true);
            // A plain JComponent receives input method events only when they are enabled;
            // registering no listener would otherwise drop the committed text.
            enableEvents(java.awt.AWTEvent.INPUT_METHOD_EVENT_MASK);
            setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override public void focusLost(java.awt.event.FocusEvent event) {
                    clearComposition();
                }
            });
            addComponentListener(new java.awt.event.ComponentAdapter() {
                @Override public void componentResized(java.awt.event.ComponentEvent event) { resizeSession(); }
            });
            addMouseWheelListener(this::wheel);
            copyItem.addActionListener(event -> copySelection());
            selectAllItem.addActionListener(event -> selectAll());
            pasteItem.addActionListener(event -> pasteClipboard());
            killItem.setAccelerator(KILL_SHORTCUT);
            killItem.addActionListener(event -> killProcesses());
            contextMenu.add(copyItem);
            contextMenu.add(selectAllItem);
            contextMenu.addSeparator();
            contextMenu.add(pasteItem);
            contextMenu.addSeparator();
            contextMenu.add(killItem);
            contextMenu.addPopupMenuListener(new PopupMenuListener() {
                @Override
                public void popupMenuWillBecomeVisible(PopupMenuEvent event) {
                    copyItem.setEnabled(hasSelection());
                    selectAllItem.setEnabled(frame != null);
                    killItem.setEnabled(canKillProcesses());
                }

                @Override
                public void popupMenuWillBecomeInvisible(PopupMenuEvent event) {
                    menuShown = false;
                }

                @Override
                public void popupMenuCanceled(PopupMenuEvent event) {
                    menuShown = false;
                }
            });
            MouseAdapter mouse = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent event) {
                    requestFocusInWindow();
                    menuShown = false;
                    selecting = false;
                    linkGesture = false;
                    pressedLink = null;
                    int modifiers = event.getModifiersEx();
                    int keys = InputEvent.CTRL_DOWN_MASK | InputEvent.META_DOWN_MASK | InputEvent.ALT_DOWN_MASK
                            | InputEvent.SHIFT_DOWN_MASK | InputEvent.ALT_GRAPH_DOWN_MASK;
                    if (SwingUtilities.isLeftMouseButton(event) && (modifiers & keys) == LINK_MODIFIER) {
                        pressedLink = hyperlinkAt(event.getPoint());
                        if (pressedLink != null) {
                            linkGesture = true;
                            pressedButton = TerminalSession.MouseButton.NONE;
                            event.consume();
                            return;
                        }
                    }
                    if (SwingUtilities.isRightMouseButton(event) && (!pointerReported() || event.isShiftDown())) {
                        pressedButton = TerminalSession.MouseButton.NONE;
                        menuShown = true;
                        contextMenu.show(TerminalCanvas.this, event.getX(), event.getY());
                        event.consume();
                        return;
                    }
                    if (SwingUtilities.isLeftMouseButton(event) && (event.isShiftDown() || !pointerReported())) {
                        pressedButton = TerminalSession.MouseButton.NONE;
                        beginSelection(event);
                        event.consume();
                        return;
                    }
                    pressedButton = mouseButton(event);
                    reportMouse(event, pressedButton, TerminalSession.MouseAction.PRESS);
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    if (linkGesture && SwingUtilities.isLeftMouseButton(event)) {
                        URI link = pressedLink;
                        pressedLink = null;
                        linkGesture = false;
                        if (link != null && link.equals(hyperlinkAt(event.getPoint()))) {
                            openHyperlink(link);
                        }
                        event.consume();
                        return;
                    }
                    if (menuShown) {
                        menuShown = false;
                        pressedButton = TerminalSession.MouseButton.NONE;
                        event.consume();
                        return;
                    }
                    if (selecting) {
                        selecting = false;
                        if (!selectionDragged) {
                            clearSelection();
                        }
                        event.consume();
                        return;
                    }
                    TerminalSession.MouseButton button = pressedButton == TerminalSession.MouseButton.NONE
                            ? mouseButton(event)
                            : pressedButton;
                    pressedButton = TerminalSession.MouseButton.NONE;
                    reportMouse(event, button, TerminalSession.MouseAction.RELEASE);
                }

                @Override
                public void mouseDragged(MouseEvent event) {
                    if (linkGesture) {
                        pressedLink = null;
                        event.consume();
                        return;
                    }
                    if (selecting) {
                        TerminalFrame current = frame;
                        if (current != null) {
                            Point cell = selectionCellAt(event.getPoint(), current);
                            if (cell != null) {
                                selectionCaret = cell;
                                selectionDragged = true;
                                repaint();
                            }
                        }
                        event.consume();
                        return;
                    }
                    TerminalFrame current = frame;
                    if (current != null && (current.mouse().anyMotion()
                            || (current.mouse().buttonMotion() && pressedButton != TerminalSession.MouseButton.NONE))) {
                        reportMouse(event, pressedButton, TerminalSession.MouseAction.MOTION);
                    }
                }

                @Override
                public void mouseMoved(MouseEvent event) {
                    setCursor(Cursor.getPredefinedCursor(hyperlinkAt(event.getPoint()) == null
                            ? Cursor.DEFAULT_CURSOR : Cursor.HAND_CURSOR));
                    TerminalFrame current = frame;
                    if (current != null && current.mouse().anyMotion()) {
                        reportMouse(event, TerminalSession.MouseButton.NONE, TerminalSession.MouseAction.MOTION);
                    }
                }
            };
            addMouseListener(mouse);
            addMouseMotionListener(mouse);
            addKeyListener(new KeyAdapter() {
                @Override public void keyPressed(KeyEvent event) {
                    if (KILL_SHORTCUT.equals(KeyStroke.getKeyStrokeForEvent(event))) {
                        // Let the console binding handle this before the app-wide Quit accelerator.
                        return;
                    }
                    TerminalSession current = session;
                    if (current == null) return;
                    boolean shift = event.isShiftDown(), alt = event.isAltDown(), control = event.isControlDown();
                    if ((event.getKeyCode() == KeyEvent.VK_C && control && shift)
                            || (event.getKeyCode() == KeyEvent.VK_INSERT && control)
                            || (event.getKeyCode() == KeyEvent.VK_C && control && !shift && !alt && hasSelection())) {
                        copySelection();
                        event.consume();
                        return;
                    }
                    if ((event.getKeyCode() == KeyEvent.VK_V && control && !alt)
                            || (event.getKeyCode() == KeyEvent.VK_INSERT && shift)) {
                        pasteClipboard();
                        event.consume();
                        return;
                    }
                    if (event.getKeyCode() == KeyEvent.VK_ESCAPE && hasSelection() && !control && !alt) {
                        clearSelection();
                        event.consume();
                        return;
                    }
                    if (!control && !alt && !modifier(event.getKeyCode())) {
                        clearSelection();
                    }
                    TerminalSession.Key key = special(event.getKeyCode());
                    if (key != null) {
                        current.key(key, shift, alt, control);
                        event.consume();
                    } else if (control && !altGraph(event)
                            && event.getKeyCode() >= KeyEvent.VK_A && event.getKeyCode() <= KeyEvent.VK_Z) {
                        current.text(String.valueOf((char) (event.getKeyCode() - KeyEvent.VK_A + 1)));
                        event.consume();
                    }
                }

                @Override public void keyTyped(KeyEvent event) {
                    char value = event.getKeyChar();
                    boolean altGraph = altGraph(event);
                    if (session == null || (event.isControlDown() && !altGraph)
                            || (event.isAltDown() && !altGraph) || value == KeyEvent.CHAR_UNDEFINED) return;
                    clearSelection();
                    if (Character.isHighSurrogate(value)) {
                        pendingHighSurrogate = value;
                    } else if (Character.isLowSurrogate(value) && pendingHighSurrogate != 0) {
                        session.text(new String(new char[] {pendingHighSurrogate, value}));
                        pendingHighSurrogate = 0;
                    } else if (Character.isLowSurrogate(value)) {
                        return;
                    } else if (!Character.isISOControl(value)) {
                        pendingHighSurrogate = 0;
                        session.text(String.valueOf(value));
                    }
                    event.consume();
                }
            });
        }

        private boolean altGraph(KeyEvent event) {
            return (event.getModifiersEx() & InputEvent.ALT_GRAPH_DOWN_MASK) != 0;
        }

        private static boolean modifier(int keyCode) {
            return keyCode == KeyEvent.VK_SHIFT || keyCode == KeyEvent.VK_CONTROL || keyCode == KeyEvent.VK_ALT
                    || keyCode == KeyEvent.VK_META || keyCode == KeyEvent.VK_ALT_GRAPH;
        }

        /** Whether the running program asked for pointer reports, in which case right-click belongs to it. */
        private boolean pointerReported() {
            TerminalFrame current = frame;
            return current != null && (current.mouse().tracking() || current.mouse().x10());
        }

        private void beginSelection(MouseEvent event) {
            TerminalFrame current = frame;
            if (current == null) {
                return;
            }
            Point cell = selectionCellAt(event.getPoint(), current);
            if (cell == null) {
                return;
            }
            if (event.isShiftDown() && selectionAnchor != null) {
                selectionCaret = cell;
                selectionDragged = true;
                selecting = true;
                repaint();
                return;
            }
            selectionAnchor = cell;
            selectionCaret = cell;
            selectionDragged = false;
            selecting = true;
            repaint();
        }

        /** Grid cell under a point, clamped to the visible grid so a drag outside still selects. */
        private Point selectionCellAt(Point point, TerminalFrame current) {
            int cw = cellWidth(), ch = cellHeight();
            Point origin = gridOrigin(cw, ch);
            int column = Math.floorDiv(point.x - origin.x, cw);
            int row = Math.floorDiv(point.y - origin.y, ch);
            column = Math.max(0, Math.min(current.columns() - 1, column));
            row = Math.max(0, Math.min(current.rows() - 1, row));
            return new Point(column, row);
        }

        private boolean hasSelection() {
            return selectionDragged && selectionAnchor != null && selectionCaret != null && frame != null;
        }

        private void clearSelection() {
            if (selectionAnchor == null && selectionCaret == null) {
                return;
            }
            selectionAnchor = null;
            selectionCaret = null;
            selecting = false;
            selectionDragged = false;
            repaint();
        }

        private void selectAll() {
            TerminalFrame current = frame;
            if (current == null) {
                return;
            }
            selectionAnchor = new Point(0, 0);
            selectionCaret = new Point(current.columns() - 1, current.rows() - 1);
            selectionDragged = true;
            selecting = false;
            repaint();
        }

        private Point selectionStart() {
            if (selectionAnchor == null || selectionCaret == null) {
                return null;
            }
            return compare(selectionAnchor, selectionCaret) <= 0 ? selectionAnchor : selectionCaret;
        }

        private Point selectionEnd() {
            if (selectionAnchor == null || selectionCaret == null) {
                return null;
            }
            return compare(selectionAnchor, selectionCaret) <= 0 ? selectionCaret : selectionAnchor;
        }

        private static int compare(Point first, Point second) {
            return first.y != second.y ? Integer.compare(first.y, second.y) : Integer.compare(first.x, second.x);
        }

        /** Copies the selected grid text, trimming trailing blanks from each line. */
        private void copySelection() {
            String text = selectedText();
            if (text.isEmpty()) {
                return;
            }
            try {
                Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
                clearSelection();
            } catch (RuntimeException e) {
                I.warn("danaan", e);
            }
        }

        private String selectedText() {
            TerminalFrame current = frame;
            if (current == null || !hasSelection()) {
                return "";
            }
            return TerminalSelection.text(current, selectionStart(), selectionEnd());
        }

        /** Paints the selection wash below the glyphs so the text stays readable. */
        private void paintSelection(Graphics2D g, int x0, int y0, int cw, int ch, TerminalFrame current) {
            if (!hasSelection()) {
                return;
            }
            Point start = selectionStart(), end = selectionEnd();
            int columns = current.columns();
            List<TerminalFrame.Cell> cells = current.cells();
            g.setColor(Theme.SELECTION);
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
                int width = rowEnd - rowStart + 1;
                if (cells.get(row * columns + rowEnd).width() == 2) {
                    width++;
                }
                g.fillRect(x0 + rowStart * cw, y0 + row * ch, width * cw, ch);
            }
        }

        /** Rebuilds the four faces from the console settings when the family or size changes. */
        void applyFont() {
            terminalFont = TerminalFonts.font();
            boldFont = terminalFont.deriveFont(Font.BOLD);
            italicFont = terminalFont.deriveFont(Font.ITALIC);
            boldItalicFont = terminalFont.deriveFont(Font.BOLD | Font.ITALIC);
            fallbackFonts.clear();
            setFont(terminalFont);
            revalidate();
            repaint();
        }

        /** Reloads the image at the configured path, keeping the canvas working when it is missing. */
        void reloadBackground() {
            ConsoleSettings console = ConsoleSettings.get();
            String source = Theme.isDark() ? console.backgroundImageDark.get() : console.backgroundImageLight.get();
            if (Objects.equals(source, backgroundSource)) {
                return;
            }
            backgroundSource = source;
            if (source == null || source.isBlank()) {
                backgroundImage = null;
                fittedBackground = null;
                repaint();
                return;
            }
            // Decode and reduce the picture off the EDT: a big camera image used to freeze the
            // whole window here. The previous picture stays visible until its replacement is ready.
            ConsoleBackgrounds.loadAsync(source, BACKGROUND_MAX_EDGE, image -> {
                if (!source.equals(backgroundSource)) {
                    return;
                }
                backgroundImage = image;
                fittedBackground = null;
                repaint();
            });
        }

        /** Re-reads the picture opacity for the active colour scheme after the setting changed. */
        void applyBackgroundOpacity() {
            cellBackgroundAlpha = ConsoleBackgrounds.overlayAlpha(ConsoleSettings.get().backgroundOpacity(Theme.isDark()));
            repaint();
        }

        /** Re-reads how the picture is fitted for the active colour scheme. */
        void applyBackgroundFit() {
            backgroundFit = ConsoleSettings.get().backgroundFit(Theme.isDark());
            fittedBackground = null;
            repaint();
        }

        /** Re-reads where the covered picture is anchored for the active colour scheme. */
        void applyBackgroundPosition() {
            backgroundPosition = ConsoleSettings.get().backgroundPosition(Theme.isDark());
            fittedBackground = null;
            repaint();
        }

        /** Returns the background fitted to the canvas, reusing the last result across repaints. */
        private BufferedImage fitBackground(int width, int height) {
            BufferedImage source = backgroundImage;
            if (source == null || width <= 0 || height <= 0) {
                return null;
            }
            if (fittedBackground != null && fittedWidth == width && fittedHeight == height) {
                return fittedBackground;
            }
            fittedBackground = backgroundFit == ConsoleSettings.Fit.CONTAIN
                    ? ConsoleBackgrounds.contain(source, width, height)
                    : ConsoleBackgrounds.cover(source, width, height, backgroundPosition.x(), backgroundPosition.y());
            fittedWidth = width;
            fittedHeight = height;
            return fittedBackground;
        }

        private void pasteClipboard() {
            clearSelection();
            TerminalSession current = session;
            if (current != null && current.isRunning("opencode")) {
                // OpenCode binds Ctrl+V itself and reads the native clipboard, including images.
                current.text("\u0016");
                return;
            }
            try {
                String value = (String) java.awt.Toolkit.getDefaultToolkit().getSystemClipboard()
                        .getData(java.awt.datatransfer.DataFlavor.stringFlavor);
                if (value.length() > 100_000) {
                    javax.swing.JOptionPane.showMessageDialog(this, "クリップボードの内容が長すぎるため貼り付けできません。",
                            "ターミナル", javax.swing.JOptionPane.WARNING_MESSAGE);
                    return;
                }
                if (value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
                    if (javax.swing.JOptionPane.showConfirmDialog(this,
                            "複数行の貼り付けはコマンドを実行することがあります。貼り付けますか？",
                            "ターミナルへの貼り付け", javax.swing.JOptionPane.YES_NO_OPTION,
                            javax.swing.JOptionPane.WARNING_MESSAGE) != javax.swing.JOptionPane.YES_OPTION) return;
                }
                if (session != null) session.paste(value);
            } catch (Exception ignored) {
                // Clipboard access can be denied by the desktop environment.
            }
        }

        private TerminalSession.Key special(int code) {
            return switch (code) {
            case KeyEvent.VK_ENTER -> TerminalSession.Key.ENTER;
            case KeyEvent.VK_TAB -> TerminalSession.Key.TAB;
            case KeyEvent.VK_BACK_SPACE -> TerminalSession.Key.BACKSPACE;
            case KeyEvent.VK_ESCAPE -> TerminalSession.Key.ESCAPE;
            case KeyEvent.VK_UP -> TerminalSession.Key.UP;
            case KeyEvent.VK_DOWN -> TerminalSession.Key.DOWN;
            case KeyEvent.VK_LEFT -> TerminalSession.Key.LEFT;
            case KeyEvent.VK_RIGHT -> TerminalSession.Key.RIGHT;
            case KeyEvent.VK_HOME -> TerminalSession.Key.HOME;
            case KeyEvent.VK_END -> TerminalSession.Key.END;
            case KeyEvent.VK_INSERT -> TerminalSession.Key.INSERT;
            case KeyEvent.VK_DELETE -> TerminalSession.Key.DELETE;
            case KeyEvent.VK_PAGE_UP -> TerminalSession.Key.PAGE_UP;
            case KeyEvent.VK_PAGE_DOWN -> TerminalSession.Key.PAGE_DOWN;
            case KeyEvent.VK_F1 -> TerminalSession.Key.F1; case KeyEvent.VK_F2 -> TerminalSession.Key.F2;
            case KeyEvent.VK_F3 -> TerminalSession.Key.F3; case KeyEvent.VK_F4 -> TerminalSession.Key.F4;
            case KeyEvent.VK_F5 -> TerminalSession.Key.F5; case KeyEvent.VK_F6 -> TerminalSession.Key.F6;
            case KeyEvent.VK_F7 -> TerminalSession.Key.F7; case KeyEvent.VK_F8 -> TerminalSession.Key.F8;
            case KeyEvent.VK_F9 -> TerminalSession.Key.F9; case KeyEvent.VK_F10 -> TerminalSession.Key.F10;
            case KeyEvent.VK_F11 -> TerminalSession.Key.F11; case KeyEvent.VK_F12 -> TerminalSession.Key.F12;
            default -> null;
            };
        }

        void setFrame(TerminalFrame value) {
            if (frame != null && (frame.columns() != value.columns() || frame.rows() != value.rows())) {
                clearSelection();
            }
            frame = value;
            if (value.cursorColumn() >= 0 && value.cursorRow() >= 0) {
                lastCursorColumn = value.cursorColumn();
                lastCursorRow = value.cursorRow();
                hasCursorPosition = true;
            }
            repaint();
        }

        /** Drops a preedit which can no longer be committed, e.g. after focus or session changes. */
        void clearComposition() {
            if (!composition.isEmpty()) {
                composition = "";
                repaint();
            }
        }

        private int caretColumn() {
            if (frame != null && frame.cursorColumn() >= 0) {
                return frame.cursorColumn();
            }
            return hasCursorPosition ? lastCursorColumn : 0;
        }

        private int caretRow() {
            if (frame != null && frame.cursorRow() >= 0) {
                return frame.cursorRow();
            }
            return hasCursorPosition ? lastCursorRow : 0;
        }

        @Override
        public InputMethodRequests getInputMethodRequests() {
            return inputRequests;
        }

        @Override
        protected void processInputMethodEvent(InputMethodEvent event) {
            if (event.getID() != InputMethodEvent.INPUT_METHOD_TEXT_CHANGED) {
                // Caret movement inside the preedit does not change the text to draw.
                return;
            }
            AttributedCharacterIterator text = event.getText();
            StringBuilder value = new StringBuilder();
            if (text != null) {
                for (char c = text.first(); c != CharacterIterator.DONE; c = text.next()) {
                    value.append(c);
                }
            }
            int committed = Math.min(event.getCommittedCharacterCount(), value.length());
            if (committed > 0) {
                TerminalSession current = session;
                if (current != null) {
                    clearSelection();
                    current.text(value.substring(0, committed));
                }
            }
            composition = committed < value.length() ? value.substring(committed) : "";
            repaint();
        }

        /** The cell just after the preedit; the IME opens its candidate window below it. */
        private Rectangle caretCell() {
            int cw = cellWidth(), ch = cellHeight();
            Point origin = gridOrigin(cw, ch);
            int columns = frame == null ? 1 : Math.max(1, frame.columns());
            int rows = frame == null ? 1 : Math.max(1, frame.rows());
            int column = caretColumn();
            int row = caretRow();
            int end = column + compositionWidth(cw);
            row = Math.min(rows - 1, row + end / columns);
            column = end % columns;
            return new Rectangle(origin.x + column * cw, origin.y + row * ch, cw, ch);
        }

        private int cellWidth() {
            return Math.max(1, getFontMetrics(terminalFont).charWidth('M'));
        }

        private int cellHeight() {
            return Math.max(1, getFontMetrics(terminalFont).getHeight());
        }

        private Point gridOrigin(int cw, int ch) {
            Insets insets = getInsets();
            int columns = frame == null ? 1 : frame.columns();
            int rows = frame == null ? 1 : frame.rows();
            return new Point(
                    insets.left + Math.max(0, (getWidth() - insets.left - insets.right - columns * cw) / 2),
                    insets.top + Math.max(0, (getHeight() - insets.top - insets.bottom - rows * ch) / 2));
        }

        /** The configured face, or a fallback which can draw an icon the primary lacks. */
        private Font fontFor(TerminalFrame.Cell cell) {
            Font primary = cell.bold() ? cell.italic() ? boldItalicFont : boldFont
                    : cell.italic() ? italicFont : terminalFont;
            String text = cell.text();
            if (text == null || text.isEmpty() || text.codePointAt(0) < 0x80 || primary.canDisplayUpTo(text) < 0) {
                return primary;
            }
            String key = (cell.bold() ? "b" : "") + (cell.italic() ? "i" : "") + text;
            Font cached = fallbackFonts.get(key);
            if (cached != null) {
                return cached;
            }
            Font fallback = TerminalFonts.fallback(text, cell.bold(), cell.italic());
            Font chosen = fallback == null ? primary : fallback;
            fallbackFonts.put(key, chosen);
            return chosen;
        }

        /** The grid cell under a component point, or null in the letterbox around the grid. */
        private Point cellAt(Point point) {
            TerminalFrame current = frame;
            if (current == null) {
                return null;
            }
            int cw = cellWidth(), ch = cellHeight();
            Point origin = gridOrigin(cw, ch);
            int column = (point.x - origin.x) / cw;
            int row = (point.y - origin.y) / ch;
            if (point.x < origin.x || point.y < origin.y || column >= current.columns() || row >= current.rows()) {
                return null;
            }
            return new Point(column, row);
        }

        private URI hyperlinkAt(Point point) {
            Point cell = cellAt(point);
            return cell == null ? null : frame.hyperlinkAt(cell.x, cell.y);
        }

        private void openHyperlink(URI link) {
            Thread.ofVirtual().name("danaan-console-open-link").start(() -> {
                try {
                    Desktop.getDesktop().browse(link);
                } catch (IOException | UnsupportedOperationException | SecurityException e) {
                    SwingUtilities.invokeLater(() -> {
                        if (hostWindow != null) {
                            new ARXToast(SwingUtilities.getRootPane(hostWindow)).show(ARXToast.Severity.WARNING,
                                    Translations.text("Could not open the link in your browser."));
                        }
                    });
                }
            });
        }

        /** Reports a click to the running program when it asked for mouse tracking. */
        private void reportMouse(MouseEvent event, TerminalSession.MouseButton button,
                TerminalSession.MouseAction action) {
            TerminalSession current = session;
            TerminalFrame visible = frame;
            if (current == null || visible == null) {
                return;
            }
            if (action != TerminalSession.MouseAction.MOTION
                    && !(visible.mouse().tracking() || visible.mouse().x10())) {
                return;
            }
            Point cell = cellAt(event.getPoint());
            if (cell == null) {
                if (action != TerminalSession.MouseAction.RELEASE) {
                    return;
                }
                // Releasing outside the grid must still end the drag the program is tracking.
                cell = new Point(caretColumn(), caretRow());
            }
            current.mouse(action, button, cell.x, cell.y,
                    event.isShiftDown(), event.isAltDown(), event.isControlDown());
        }

        /** A tracked wheel scrolls the program; an untracked one scrolls the terminal viewport. */
        private void wheel(MouseWheelEvent event) {
            TerminalSession current = session;
            if (current == null) {
                return;
            }
            Point cell = cellAt(event.getPoint());
            int column = cell == null ? caretColumn() : cell.x;
            int row = cell == null ? caretRow() : cell.y;
            current.wheel(event.getWheelRotation(), column, row,
                    event.isShiftDown(), event.isAltDown(), event.isControlDown());
            event.consume();
        }

        private static TerminalSession.MouseButton mouseButton(MouseEvent event) {
            return switch (event.getButton()) {
            case MouseEvent.BUTTON1 -> TerminalSession.MouseButton.LEFT;
            case MouseEvent.BUTTON2 -> TerminalSession.MouseButton.MIDDLE;
            case MouseEvent.BUTTON3 -> TerminalSession.MouseButton.RIGHT;
            default -> TerminalSession.MouseButton.NONE;
            };
        }

        /** Width of the preedit in terminal cells, counting full-width characters as two. */
        private int compositionWidth(int cw) {
            if (composition.isEmpty()) {
                return 0;
            }
            FontMetrics metrics = getFontMetrics(terminalFont);
            int cells = 0;
            for (int i = 0; i < composition.length(); ) {
                int codePoint = composition.codePointAt(i);
                cells += Math.max(1, Math.round(metrics.stringWidth(new String(Character.toChars(codePoint))) / (float) cw));
                i += Character.charCount(codePoint);
            }
            return cells;
        }

        /** Draws the IME preedit at the prompt with an underline and a bar after it. */
        private void paintComposition(Graphics2D g, int x0, int y0, int cw, int ch, FontMetrics metrics) {
            int column = caretColumn();
            int row = caretRow();
            g.setFont(terminalFont);
            g.setColor(new Color(frame.foreground() & 0xFFFFFF));
            for (int i = 0; i < composition.length(); ) {
                int codePoint = composition.codePointAt(i);
                String glyph = new String(Character.toChars(codePoint));
                int cells = Math.max(1, Math.round(metrics.stringWidth(glyph) / (float) cw));
                if (column + cells > frame.columns()) {
                    column = 0;
                    row++;
                }
                if (row >= frame.rows()) {
                    return;
                }
                int x = x0 + column * cw, baseline = y0 + row * ch + metrics.getAscent();
                g.drawString(glyph, x, baseline);
                g.drawLine(x, baseline + 1, x + cw * cells, baseline + 1);
                column += cells;
                i += Character.charCount(codePoint);
            }
            if (row < frame.rows()) {
                g.setColor(new Color(frame.cursorColor() & 0xFFFFFF));
                g.fillRect(x0 + column * cw, y0 + row * ch, 2, ch);
            }
        }

        /** Reports the terminal caret so composition and candidates stay at the prompt. */
        private final class TerminalInputRequests implements InputMethodRequests {
            @Override
            public Rectangle getTextLocation(TextHitInfo offset) {
                Rectangle caret = caretCell();
                try {
                    Point screen = getLocationOnScreen();
                    caret.translate(screen.x, screen.y);
                } catch (IllegalComponentStateException e) {
                    // A hidden window has no screen position; the component rectangle is enough.
                }
                return caret;
            }

            @Override
            public TextHitInfo getLocationOffset(int x, int y) {
                return null;
            }

            @Override
            public int getInsertPositionOffset() {
                return 0;
            }

            @Override
            public AttributedCharacterIterator getCommittedText(int beginIndex, int endIndex, Attribute[] attributes) {
                return new AttributedString("").getIterator();
            }

            @Override
            public int getCommittedTextLength() {
                return 0;
            }

            @Override
            public AttributedCharacterIterator cancelLatestCommittedText(Attribute[] attributes) {
                return null;
            }

            @Override
            public AttributedCharacterIterator getSelectedText(Attribute[] attributes) {
                return null;
            }
        }

        @Override protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                // A fully opaque cell background hides the picture, so it can be skipped entirely.
                BufferedImage picture = cellBackgroundAlpha >= 1f ? null : fitBackground(getWidth(), getHeight());
                // LCD subpixel antialiasing assumes an opaque background, so fall back to grayscale
                // antialiasing while a picture actually sits behind the glyphs.
                g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, picture == null
                        ? RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB : RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
                g.setFont(terminalFont);
                if (frame == null) {
                    if (picture == null) {
                        g.setColor(getBackground());
                        g.fillRect(0, 0, getWidth(), getHeight());
                    } else {
                        g.drawImage(picture, 0, 0, null);
                    }
                    return;
                }
                FontMetrics metrics = g.getFontMetrics(terminalFont);
                int cw = Math.max(1, metrics.charWidth('M')), ch = Math.max(1, metrics.getHeight());
                Insets insets = getInsets();
                int x0 = insets.left + Math.max(0, (getWidth() - insets.left - insets.right - frame.columns() * cw) / 2);
                int y0 = insets.top + Math.max(0, (getHeight() - insets.top - insets.bottom - frame.rows() * ch) / 2);
                int defaultBackground = frame.background() & 0xFFFFFF;
                if (picture == null) {
                    g.setColor(new Color(defaultBackground));
                    g.fillRect(0, 0, getWidth(), getHeight());
                } else {
                    // Transparent pixels in the picture show the terminal colour, never black; the
                    // contain fit also leaves transparent margins around the picture.
                    g.setColor(new Color(defaultBackground));
                    g.fillRect(0, 0, getWidth(), getHeight());
                    g.drawImage(picture, 0, 0, null);
                    // Dim the picture in the letterbox around the grid so it matches the cells.
                    Shape clip = g.getClip();
                    Area outside = new Area(new Rectangle(0, 0, getWidth(), getHeight()));
                    outside.subtract(new Area(new Rectangle(x0, y0, frame.columns() * cw, frame.rows() * ch)));
                    g.setClip(outside);
                    g.setColor(new Color(defaultBackground));
                    g.setComposite(AlphaComposite.SrcOver.derive(cellBackgroundAlpha));
                    g.fillRect(0, 0, getWidth(), getHeight());
                    g.setComposite(AlphaComposite.SrcOver);
                    g.setClip(clip);
                }
                List<TerminalFrame.Cell> cells = frame.cells();
                if (picture != null) {
                    g.setComposite(AlphaComposite.SrcOver.derive(cellBackgroundAlpha));
                }
                for (int row = 0; row < frame.rows(); row++) for (int col = 0; col < frame.columns(); col++) {
                    TerminalFrame.Cell cell = cells.get(row * frame.columns() + col);
                    g.setColor(new Color(cell.background() & 0xFFFFFF));
                    g.fillRect(x0 + col * cw, y0 + row * ch, cw, ch);
                }
                if (picture != null) {
                    g.setComposite(AlphaComposite.SrcOver);
                }
                paintSelection(g, x0, y0, cw, ch, frame);
                for (int row = 0; row < frame.rows(); row++) for (int col = 0; col < frame.columns(); col++) {
                    TerminalFrame.Cell cell = cells.get(row * frame.columns() + col);
                    if (cell.width() == 0 || cell.text() == null || cell.text().isEmpty()) continue;
                    int x = x0 + col * cw, baseline = y0 + row * ch + metrics.getAscent();
                    g.setColor(new Color(cell.foreground() & 0xFFFFFF));
                    g.setFont(fontFor(cell));
                    // Block elements are drawn as geometry: a font's block glyph usually leaves a
                    // hairline of the cell background, which shows up as gaps in pixel-art logos.
                    if (!TerminalBlocks.paint(g, cell.text(), x, y0 + row * ch, cw * cell.width(), ch)) {
                        g.drawString(cell.text(), x, baseline);
                    }
                    if (cell.underline() || cell.hyperlink() != null) {
                        g.drawLine(x, baseline + 1, x + cw * cell.width(), baseline + 1);
                    }
                    if (cell.strikethrough()) g.drawLine(x, baseline - ch / 3, x + cw * cell.width(), baseline - ch / 3);
                }
                if (!composition.isEmpty()) {
                    paintComposition(g, x0, y0, cw, ch, metrics);
                } else if (frame.cursor() != TerminalFrame.Cursor.HIDDEN) {
                    int x = x0 + frame.cursorColumn() * cw, y = y0 + frame.cursorRow() * ch;
                    g.setColor(new Color(frame.cursorColor() & 0xFFFFFF));
                    switch (frame.cursor()) {
                    case BLOCK -> { g.setComposite(java.awt.AlphaComposite.SrcOver.derive(.45f)); g.fillRect(x, y, cw, ch); }
                    case BAR -> g.fillRect(x, y, 2, ch);
                    case UNDERLINE -> g.fillRect(x, y + ch - 2, cw, 2);
                    default -> { }
                    }
                }
            } finally {
                g.dispose();
            }
        }
    }
}
