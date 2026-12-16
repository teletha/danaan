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

import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Window;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.event.WindowFocusListener;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JViewport;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.setting.ConsoleSettings;
import tuatha.de.danaan.setting.WindowSettings;
import kiss.I;
import laevatain.component.ARXButton;
import laevatain.component.ARXContextMenu;
import laevatain.component.ARXFileChooser;
import laevatain.component.ARXLabel;
import laevatain.component.ARXSplitPane;
import laevatain.composite.ARXNavList;
import laevatain.composite.ARXSectionListPanel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;

/** The console activity: shell sessions managed as a vertical tab strip. */
public final class ConsolePanel extends JPanel {

    /** The program whose presence swaps the tab icon and title. */
    private static final String RUNNING_PROGRAM = "opencode";

    /** How long a restored tab may take to report its opencode process before it is treated as gone. */
    private static final long LAUNCH_GRACE = 15_000;

    /** The phase step which makes one equalizer cycle take about 1.8 seconds. */
    private static final float ACTIVITY_STEP = 80f / 1_800f;

    private final ARXNavList tabList = new ARXNavList();

    private final JPanel host = new JPanel(new BorderLayout());

    private final List<ConsoleTab> tabs = new ArrayList<>();

    /** Includes recently closed tabs whose shell cleanup is still running. */
    private final List<CompletableFuture<Void>> pendingTerminations = new ArrayList<>();

    /** Supplies the folder a new console starts in when no tab is active. */
    private final Supplier<Path> defaultDirectory;

    /** Switches the main window to this activity when a notification reveals one of its tabs. */
    private final Runnable activityActivator;

    private ConsoleTab active;

    /** True while this activity is the visible card, so a notification on the active tab is read. */
    private boolean visible;

    /** Receives whether any opencode tab still has an unread notification. */
    private Consumer<Boolean> unreadListener = value -> {
    };

    /** The window whose focus decides whether a notification is actually on screen. */
    private Window focusWindow;

    private final WindowFocusListener windowFocusListener = new WindowAdapter() {
        @Override
        public void windowGainedFocus(WindowEvent event) {
            if (visible) {
                clearUnread(active);
            }
        }
    };

    /** Polls the shell's process tree so a tab can show that opencode is running. */
    private final Timer processPoll;

    /** Animates the trailing equalizer while an opencode session is executing. */
    private final Timer activityAnimation;

    private float activityPhase;

    /** Normalized directories which currently have a running opencode session. */
    private Set<String> activeDirectories = Set.of();

    private boolean activityPolling;

    /** Whether the saved tabs were already restored; restore waits until the activity is shown. */
    private boolean restored;

    /** True while restoring, so the loaded state is not written back immediately. */
    private boolean restoring;

    public ConsolePanel(Supplier<Path> defaultDirectory) {
        this(defaultDirectory, () -> {
        });
    }

    public ConsolePanel(Supplier<Path> defaultDirectory, Runnable activityActivator) {
        this.defaultDirectory = defaultDirectory;
        this.activityActivator = activityActivator == null ? () -> {
        } : activityActivator;
        TerminalSurface.bindKillShortcut(this, () -> killProcesses(active));
        setLayout(new MigLayout("insets 0, hideMode 3"));
        setBackground(Theme.BACKGROUND);
        host.setOpaque(true);
        host.setBackground(Theme.BACKGROUND);

        ARXSplitPane split = new ARXSplitPane(JSplitPane.HORIZONTAL_SPLIT, tabPane(), host).lineDivider();
        split.setBackground(Theme.BACKGROUND);
        split.setDividerSize(5);
        split.setResizeWeight(0.0);
        split.setContinuousLayout(true);
        split.setBorder(null);
        split.setDividerLocation(WindowSettings.sidebarDivider());
        add(split, "grow, push");
        processPoll = new Timer(1000, event -> {
            pollProcessBadges();
            pollActivity();
        });
        activityAnimation = new Timer(80, event -> animateActivity());
        activityAnimation.setCoalesce(true);
        showEmptyState();
    }

    /** Restores the saved tabs when the activity is first shown, or re-activates the current one. */
    public void ensureOpen() {
        visible = true;
        if (!restored) {
            restored = true;
            restore();
        }
        if (tabs.isEmpty()) {
            // A first run (and a fresh install) still deserves one console; an explicitly saved
            // empty rail stays empty until the user opens a tab again.
            if (!ConsoleSettings.get().initialized.get()) {
                open(defaultDirectory == null ? null : defaultDirectory.get());
            }
        } else if (active == null) {
            select(tabs.getFirst().id);
        } else {
            surface(active).setActive(true);
        }
        processPoll.start();
        activityAnimation.start();
        pollProcessBadges();
        pollActivity();
        clearUnread(active);
    }

    /** Stops polling while another activity covers this pane; the shells keep running. */
    public void deactivate() {
        visible = false;
        processPoll.stop();
        activityAnimation.stop();
        if (active != null && active.surface != null) {
            active.surface.setActive(false);
        }
    }

    @Override
    public void addNotify() {
        super.addNotify();
        Window window = SwingUtilities.getWindowAncestor(this);
        if (window != null && window != focusWindow) {
            if (focusWindow != null) {
                focusWindow.removeWindowFocusListener(windowFocusListener);
            }
            focusWindow = window;
            window.addWindowFocusListener(windowFocusListener);
        }
    }

    @Override
    public void removeNotify() {
        if (focusWindow != null) {
            focusWindow.removeWindowFocusListener(windowFocusListener);
            focusWindow = null;
        }
        super.removeNotify();
    }

    private void pollProcessBadges() {
        for (ConsoleTab tab : tabs) {
            if (tab.surface != null) {
                tab.surface.pollOpenCode();
            }
        }
    }

    /** Applies a process check to the tab on the event dispatch thread. */
    private void updateProcessBadge(ConsoleTab tab, boolean running) {
        if (!tabs.contains(tab) || !running && tab.opencode && System.currentTimeMillis() < tab.opencodeGraceUntil) {
            return;
        }
        if (running) {
            tab.opencodeGraceUntil = 0;
        }
        if (running == tab.opencode) {
            return;
        }
        tab.opencode = running;
        if (!running) {
            tab.opencodeSession = null;
        }
        tab.busy = running && activeDirectories.contains(OpenCodeStatus.directoryKey(tab.directory));
        updateTabAppearance(tab);
        save();
    }

    /** Refreshes the process state and persists it before the application exits. */
    public void flushState() {
        if (!restored && ConsoleSettings.get().initialized.get()) {
            // The saved rail has not been loaded yet: writing the empty in-memory list would erase it.
            return;
        }
        for (ConsoleTab tab : tabs) {
            if (tab.surface != null) {
                updateProcessBadge(tab, tab.surface.isRunning(RUNNING_PROGRAM));
            }
            if (tab.opencode && tab.surface != null) {
                String session = OpenCodeSessions.latest(tab.directory);
                if (session != null) {
                    tab.opencodeSession = session;
                }
            }
        }
        save();
    }

    /** Reopens the exact session when it still exists, otherwise the last session in the folder. */
    private static String opencodeCommand(String session) {
        if (session != null && session.matches("[A-Za-z0-9_-]{1,128}") && OpenCodeSessions.exists(session)) {
            return RUNNING_PROGRAM + " --session " + session;
        }
        return RUNNING_PROGRAM + " --continue";
    }

    /** The leading icon and title carry the opencode state; the subtitle keeps the directory. */
    private void updateTabAppearance(ConsoleTab tab) {
        ARXNavList.Row row = tabList.row(tab.id);
        if (row == null) {
            return;
        }
        if (tab.opencode) {
            row.setTitle(RUNNING_PROGRAM);
            row.setToolTipText(tab.directory + "  ·  " + RUNNING_PROGRAM);
        } else {
            row.setTitle(label(tab.directory));
            row.setToolTipText(tab.directory.toString());
        }
        updateTabIcon(tab);
    }

    /** Marks a running opencode tab with the code-tags icon and its live equalizer. */
    private void updateTabIcon(ConsoleTab tab) {
        ARXNavList.Row row = tabList.row(tab.id);
        if (row == null) {
            return;
        }
        Icon icon;
        if (tab.opencode) {
            icon = Icons.of("mdi:code-tags", 16, Theme.ACCENT);
            if (tab.surface == null) {
                // A restored tab starts its shell on first selection, so it has nothing to animate yet.
                row.clearTrailing();
            } else {
                // Keep the slot while opencode is idle so starting a prompt does not shift the title.
                tab.equalizer.setActive(tab.busy);
                row.setTrailing(tab.equalizer);
            }
        } else {
            icon = Icons.of("mdi:console", 16, Theme.MUTED);
            row.clearTrailing();
        }
        row.setIcon(tab.unread ? new ConsoleUnreadIcon(icon) : icon);
        row.repaint();
    }

    /** Advances the equalizer while any opencode session is executing. */
    private void animateActivity() {
        boolean active = false;
        for (ConsoleTab tab : tabs) {
            if (animates(tab)) {
                active = true;
                break;
            }
        }
        if (!active) {
            return;
        }
        activityPhase = (activityPhase + ACTIVITY_STEP) % 1f;
        for (ConsoleTab tab : tabs) {
            if (animates(tab)) {
                tab.equalizer.setPhase(activityPhase);
                ARXNavList.Row row = tabList.row(tab.id);
                if (row != null) {
                    row.repaint();
                }
            }
        }
    }

    /** Whether the tab has a live opencode session which is currently executing. */
    private static boolean animates(ConsoleTab tab) {
        return tab.opencode && tab.surface != null && tab.busy;
    }

    /** Fetches the opencode server's active sessions without blocking the event thread. */
    private void pollActivity() {
        if (activityPolling) {
            return;
        }
        activityPolling = true;
        Thread.ofVirtual().name("danaan-opencode-status").start(() -> {
            Set<String> directories;
            try {
                directories = OpenCodeStatus.activeDirectories();
            } catch (RuntimeException e) {
                directories = Set.of();
            }
            Set<String> result = directories;
            SwingUtilities.invokeLater(() -> {
                activityPolling = false;
                applyActiveDirectories(result);
            });
        });
    }

    private void applyActiveDirectories(Set<String> directories) {
        activeDirectories = Set.copyOf(directories);
        for (ConsoleTab tab : tabs) {
            boolean busy = tab.opencode && tab.surface != null
                    && activeDirectories.contains(OpenCodeStatus.directoryKey(tab.directory));
            if (busy != tab.busy) {
                tab.busy = busy;
                updateTabIcon(tab);
            }
        }
    }

    /** Opens a console in the folder (or the user's home) and selects its tab. */
    public void open(Path directory) {
        Path folder = directory;
        if (folder == null || !Files.isDirectory(folder)) {
            folder = Path.of(System.getProperty("user.home"));
        }
        folder = folder.toAbsolutePath().normalize();
        select(addTab(folder).id);
    }

    /** Opens another console in the active tab's folder, or the default folder. */
    public void openConsole() {
        openDefault();
    }

    /** Asks for a folder and opens a console there. */
    public void openConsoleInFolder() {
        chooseDirectory();
    }

    /** Opens another shell in the active tab's folder. */
    public void duplicateConsole() {
        if (active != null) {
            duplicate(active);
        }
    }

    /** Force-stops the processes running in the active console. */
    public void killActiveProcesses() {
        if (active != null) {
            killProcesses(active);
        }
    }

    /** Closes the active console tab. */
    public void closeConsole() {
        if (active != null) {
            close(active);
        }
    }

    /** Whether a console tab is selected and can receive a command. */
    public boolean hasActiveConsole() {
        return active != null;
    }

    /** Whether the active console has running processes which can be force-stopped. */
    public boolean canKillActiveProcesses() {
        return active != null && active.surface != null && active.surface.canKillProcesses();
    }

    /** Adds the tab row and model without starting its shell; the shell starts when selected. */
    private ConsoleTab addTab(Path folder) {
        return addTab(folder, false, null);
    }

    /** Adds a tab, optionally restoring the opencode session which was on screen. */
    private ConsoleTab addTab(Path folder, boolean opencode, String session) {
        ConsoleTab tab = new ConsoleTab(folder);
        tab.opencode = opencode;
        tab.launchOpencode = opencode;
        tab.opencodeSession = opencode ? session : null;
        tabs.add(tab);
        ARXNavList.Row row = tabList.add(tab.id, label(folder), Icons.of("mdi:console", 16, Theme.MUTED));
        row.setSubtitle(folder.toString());
        row.setToolTipText(folder.toString());
        row.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseReleased(MouseEvent event) {
                if (event.getButton() == MouseEvent.BUTTON2) {
                    close(tab);
                }
            }
        });
        if (opencode) {
            updateTabAppearance(tab);
        }
        return tab;
    }

    /** Creates the shell for a tab on first use and wires its directory reports. */
    private TerminalSurface surface(ConsoleTab tab) {
        TerminalSurface surface = tab.surface;
        if (surface == null) {
            TerminalSurface created = new TerminalSurface(tab.directory);
            created.onOpenCodeStatus(running -> updateProcessBadge(tab, running));
            created.onDirectoryChange(current -> updateDirectory(tab, current));
            created.onActivate(title -> showSurface(created, title));
            created.onUnread(title -> notificationUnread(tab, title));
            tab.surface = created;
            surface = created;
        }
        return surface;
    }

    /**
     * Resolves the session title carried by a notification to its directory. opencode can
     * broadcast a completion to several terminals, so the terminal which displayed the toast is
     * not necessarily the session it belongs to.
     */
    private void showSurface(TerminalSurface target, String title) {
        if (title == null || title.isBlank()) {
            showSurface(target);
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-session").start(() -> {
            Path directory = OpenCodeSessions.directoryForTitle(title);
            SwingUtilities.invokeLater(() -> {
                I.info("danaan", "toast activate: title=" + title + " directory=" + directory);
                if (directory != null) {
                    String key = OpenCodeStatus.directoryKey(directory);
                    for (ConsoleTab tab : tabs) {
                        if (tab.opencode && OpenCodeStatus.directoryKey(tab.directory).equals(key)) {
                            activityActivator.run();
                            select(tab.id);
                            return;
                        }
                    }
                }
                showSurface(target);
            });
        });
    }

    /** Shows the console activity, selects the tab which owns the notification and focuses its shell. */
    private void showSurface(TerminalSurface target) {
        for (ConsoleTab tab : tabs) {
            if (tab.surface == target) {
                activityActivator.run();
                select(tab.id);
                return;
            }
        }
    }

    /** Flags the opencode tab which owns a session notification as unread. */
    private void notificationUnread(ConsoleTab origin, String title) {
        if (title == null || title.isBlank()) {
            markUnreadIfOnlyOpencodeTab(origin);
            return;
        }
        Thread.ofVirtual().name("danaan-opencode-unread").start(() -> {
            Path directory = OpenCodeSessions.directoryForTitle(title);
            SwingUtilities.invokeLater(() -> {
                ConsoleTab target = directory == null ? null : opencodeTab(directory);
                if (target != null) {
                    markUnread(target);
                } else {
                    // opencode broadcasts a completion to every terminal, so the tab which happened
                    // to receive it is not necessarily the session's own. Only trust the receiver
                    // when it is the console's sole opencode tab; otherwise a broadcast would put
                    // the dot on unrelated tabs.
                    markUnreadIfOnlyOpencodeTab(origin);
                }
            });
        });
    }

    /** Attributes an otherwise unidentified notification to the receiver only when unambiguous. */
    private void markUnreadIfOnlyOpencodeTab(ConsoleTab origin) {
        if (origin == null || !tabs.contains(origin)) {
            return;
        }
        int opencodeTabs = 0;
        for (ConsoleTab tab : tabs) {
            if (tab.opencode) {
                opencodeTabs++;
            }
        }
        if (opencodeTabs == 1) {
            markUnread(origin);
        }
    }

    /** The opencode tab which shows the given directory, or null when none matches. */
    private ConsoleTab opencodeTab(Path directory) {
        String key = OpenCodeStatus.directoryKey(directory);
        for (ConsoleTab tab : tabs) {
            if (tab.opencode && OpenCodeStatus.directoryKey(tab.directory).equals(key)) {
                return tab;
            }
        }
        return null;
    }

    /** Shows the unread dot unless the message arrived on a tab the user is looking at. */
    private void markUnread(ConsoleTab tab) {
        if (tab == null || !tabs.contains(tab) || !tab.opencode || tab.unread || isViewing(tab)) {
            return;
        }
        tab.unread = true;
        updateTabIcon(tab);
        refreshUnread();
    }

    /** Whether the tab is the visible console in a focused window. */
    private boolean isViewing(ConsoleTab tab) {
        if (!visible || tab == null || tab != active) {
            return false;
        }
        Window window = focusWindow != null ? focusWindow : SwingUtilities.getWindowAncestor(this);
        return window != null && window.isFocused();
    }

    /** Clears the unread dot once the user selects the tab. */
    private void clearUnread(ConsoleTab tab) {
        if (tab == null || !tab.unread) {
            return;
        }
        tab.unread = false;
        updateTabIcon(tab);
        refreshUnread();
    }

    /** Whether any opencode tab still has an unread notification. */
    public boolean hasUnread() {
        for (ConsoleTab tab : tabs) {
            if (tab.unread) {
                return true;
            }
        }
        return false;
    }

    /** Receives whether the console activity currently has an unread notification. */
    public void onUnreadChanged(Consumer<Boolean> listener) {
        unreadListener = listener == null ? value -> {
        } : listener;
        unreadListener.accept(hasUnread());
    }

    /** Keeps the activity bar dot in step with the tab dots. */
    private void refreshUnread() {
        unreadListener.accept(hasUnread());
    }

    /** Keeps the tab caption in step with the shell after the user changes directory inside it. */
    private void updateDirectory(ConsoleTab tab, Path directory) {
        tab.directory = directory;
        if (tab.opencode) {
            tab.busy = activeDirectories.contains(OpenCodeStatus.directoryKey(directory));
        }
        ARXNavList.Row row = tabList.row(tab.id);
        if (row != null) {
            row.setTitle(tab.opencode ? RUNNING_PROGRAM : label(directory));
            row.setSubtitle(directory.toString());
            row.setToolTipText(tab.opencode ? directory + "  ·  " + RUNNING_PROGRAM : directory.toString());
            updateTabIcon(tab);
        }
        save();
    }

    /** Closes every shell; the returned futures complete when their processes exit. */
    public List<CompletableFuture<Void>> closeAll() {
        processPoll.stop();
        activityAnimation.stop();
        for (ConsoleTab tab : List.copyOf(tabs)) {
            closeSurface(tab);
        }
        // The open tabs stay in the settings: quitting must not erase the layout being restored.
        tabs.clear();
        tabList.clear();
        active = null;
        host.removeAll();
        showEmptyState();
        refreshUnread();
        return List.copyOf(pendingTerminations);
    }

    /** The vertical tab strip on the left, mirroring the file manager's folder rail. */
    private JPanel tabPane() {
        Supplier<ARXButton> add = () -> new ARXButton((String) null, Icons.plus(), ARXButton.Variant.SECONDARY,
                this::chooseDirectory);
        ARXSectionListPanel panel = new ARXSectionListPanel("コンソール", tabList.scrolled(), List.of(add))
                .padding(16, 16, 8, 16);
        panel.scroll().setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        panel.setOpaque(true);
        panel.setBackground(Theme.SIDEBAR);
        panel.setMinimumSize(new Dimension(160, 0));
        panel.setPreferredSize(new Dimension(WindowSettings.sidebarDivider(), 0));
        tabList.setOnSelect(this::select);
        tabList.setMenu(row -> tabMenu(row.key()));
        tabList.setOnReorder(this::move);
        installEmptyAreaDoubleClick(panel.scroll());
        return panel;
    }

    /** Double-clicking the blank space below the tabs opens another console, like the folder rail. */
    private void installEmptyAreaDoubleClick(JScrollPane scroll) {
        JViewport viewport = scroll.getViewport();
        for (JComponent target : new JComponent[] {(JComponent) viewport.getView(), viewport}) {
            target.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    if (SwingUtilities.isLeftMouseButton(event) && event.getClickCount() == 2) {
                        openDefault();
                    }
                }
            });
        }
    }

    private void openDefault() {
        Path directory = active != null ? active.directory
                : defaultDirectory == null ? null : defaultDirectory.get();
        open(directory);
    }

    /** Asks for a folder and opens a console there. */
    private void chooseDirectory() {
        Path start = active != null ? active.directory
                : defaultDirectory == null ? null : defaultDirectory.get();
        ARXFileChooser chooser = new ARXFileChooser("consoleAddTab", start == null ? null : start.toFile());
        chooser.setFileSelectionMode(ARXFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("コンソールを開くフォルダを選択");
        if (chooser.showOpenDialog(this) == ARXFileChooser.APPROVE_OPTION) {
            open(chooser.getSelectedFile().toPath());
        }
    }

    private void select(String id) {
        ConsoleTab tab = find(id);
        if (tab == null) {
            return;
        }
        if (active != null && active != tab && active.surface != null) {
            active.surface.setActive(false);
        }
        active = tab;
        tabList.setSelected(id);
        TerminalSurface surface = surface(tab);
        if (tab.launchOpencode) {
            tab.launchOpencode = false;
            tab.opencodeGraceUntil = System.currentTimeMillis() + LAUNCH_GRACE;
            surface.startProgram(opencodeCommand(tab.opencodeSession));
        }
        updateTabIcon(tab);
        host.removeAll();
        host.add(surface, BorderLayout.CENTER);
        host.revalidate();
        host.repaint();
        surface.setActive(true);
        clearUnread(tab);
        save();
    }

    private void close(ConsoleTab tab) {
        int index = tabs.indexOf(tab);
        if (index < 0) {
            return;
        }
        tabs.remove(index);
        tabList.remove(tab.id);
        closeSurface(tab);
        if (tabs.isEmpty()) {
            active = null;
            host.removeAll();
            showEmptyState();
            host.revalidate();
            host.repaint();
        } else if (tab == active) {
            select(tabs.get(Math.min(index, tabs.size() - 1)).id);
        }
        save();
        refreshUnread();
    }

    private void closeSurface(ConsoleTab tab) {
        if (tab.surface != null) {
            pendingTerminations.removeIf(CompletableFuture::isDone);
            pendingTerminations.add(tab.surface.termination());
            tab.surface.close();
        }
    }

    private void move(String id, int index) {
        ConsoleTab tab = find(id);
        if (tab == null) {
            return;
        }
        int from = tabs.indexOf(tab);
        int to = Math.max(0, Math.min(tabs.size() - 1, index));
        if (from == to) {
            return;
        }
        tabs.remove(from);
        tabs.add(to, tab);
        tabList.align(tabs.stream().map(item -> item.id).toList());
        save();
    }

    /** Rebuilds the rail from the last session; shells start lazily when a tab is selected. */
    private void restore() {
        ConsoleSettings settings = ConsoleSettings.get();
        if (!settings.initialized.get()) {
            return;
        }
        restoring = true;
        try {
            for (String line : settings.tabs.get().split("\\R")) {
                if (line.isBlank()) {
                    continue;
                }
                String[] fields = line.split("\t", -1);
                try {
                    Path folder = Path.of(fields[0]).toAbsolutePath().normalize();
                    boolean opencode = fields.length > 1 && Boolean.parseBoolean(fields[1].trim());
                    String session = fields.length > 2 ? fields[2].trim() : "";
                    addTab(folder, opencode, session);
                } catch (InvalidPathException e) {
                    // A path written on another platform simply has no tab here.
                }
            }
            if (!tabs.isEmpty()) {
                int index = Math.max(0, Math.min(settings.selected.get(), tabs.size() - 1));
                select(tabs.get(index).id);
            }
        } finally {
            restoring = false;
        }
    }

    /** Persists the working directory of every tab, in order, and the selected index. */
    private void save() {
        ConsoleSettings settings = ConsoleSettings.get();
        if (restoring || !restored && settings.initialized.get()) {
            // Keep the persisted rail intact until it has actually been restored.
            return;
        }
        StringBuilder text = new StringBuilder();
        for (ConsoleTab tab : tabs) {
            text.append(tab.directory).append('\t').append(tab.opencode).append('\t')
                    .append(tab.opencodeSession == null ? "" : tab.opencodeSession).append('\n');
        }
        settings.tabs.set(text.toString());
        settings.selected.set(active == null ? 0 : Math.max(0, tabs.indexOf(active)));
        settings.initialized.set(true);
    }

    private JPopupMenu tabMenu(String id) {
        ConsoleTab tab = find(id);
        return ARXContextMenu.of(menu -> {
            if (tab != null) {
                menu.menu("コンソールを複製する").action(() -> duplicate(tab));
                menu.separator();
                menu.menu(I.translate(TerminalSurface.KILL_PROCESSES_LABEL))
                        .shortcut(tab == active ? TerminalSurface.killShortcutText() : "")
                        .disableWhen(tab.surface == null || !tab.surface.canKillProcesses())
                        .action(() -> killProcesses(tab));
                menu.menu("コンソールを閉じる").action(() -> close(tab));
            }
        });
    }

    private void killProcesses(ConsoleTab tab) {
        if (tab != null && tab.surface != null) {
            tab.surface.killProcesses();
        }
    }

    /** Opens another shell in the same folder and focuses it. */
    private void duplicate(ConsoleTab tab) {
        select(addTab(tab.directory).id);
    }

    private ConsoleTab find(String id) {
        for (ConsoleTab tab : tabs) {
            if (tab.id.equals(id)) {
                return tab;
            }
        }
        return null;
    }

    private void showEmptyState() {
        JPanel empty = new JPanel(new MigLayout("insets 24, align center, hideMode 3"));
        empty.setOpaque(false);
        ARXLabel label = new ARXLabel("コンソールがありません");
        label.setForeground(Theme.MUTED);
        empty.add(label, "wrap");
        empty.add(new ARXButton("コンソールを開く", Icons.of("mdi:console", 16, Theme.MUTED),
                ARXButton.Variant.SECONDARY, this::openDefault));
        host.add(empty, BorderLayout.CENTER);
    }

    private static String label(Path directory) {
        Path name = directory.getFileName();
        return name == null ? directory.toString() : name.toString();
    }

    /** One tab: its folder, and the live terminal surface while its shell is running. */
    private static final class ConsoleTab {

        private final String id = UUID.randomUUID().toString();

        private Path directory;

        private TerminalSurface surface;

        /** True while the process tree contains opencode. */
        private boolean opencode;

        /** True while opencode is producing output, so the trailing equalizer animates. */
        private boolean busy;

        /** True when a session notification arrived while the user was not viewing this tab. */
        private boolean unread;

        /** The trailing bars which animate while this opencode tab is executing. */
        private final ConsoleEqualizerIcon equalizer = new ConsoleEqualizerIcon();

        /** True for a restored tab which must start opencode the first time it is selected. */
        private boolean launchOpencode;

        /** While opencode boots, a missing process is not an exit yet. */
        private long opencodeGraceUntil;

        /** The opencode session which was on screen; restored with {@code --session}. */
        private String opencodeSession;

        ConsoleTab(Path directory) {
            this.directory = directory;
        }
    }
}
