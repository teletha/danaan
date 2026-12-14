/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan;

import static tuatha.de.danaan.action.DanaanActions.*;

import java.awt.BasicStroke;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Desktop;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GraphicsConfiguration;
import java.awt.GraphicsDevice;
import java.awt.GraphicsEnvironment;
import java.awt.Image;
import java.awt.Insets;
import java.awt.KeyEventDispatcher;
import java.awt.KeyboardFocusManager;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.awt.font.TextAttribute;
import java.awt.image.BufferedImage;
import java.io.IOError;
import java.io.IOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSlider;
import javax.swing.KeyStroke;
import javax.swing.MenuSelectionManager;
import javax.swing.ScrollPaneConstants;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.WindowConstants;
import javax.swing.event.MenuEvent;
import javax.swing.event.MenuListener;

import com.formdev.flatlaf.extras.FlatInspector;
import com.formdev.flatlaf.extras.FlatSVGIcon;
import com.formdev.flatlaf.util.UIScale;

import imagify.Imagify;
import kiss.I;
import kiss.Variable;
import laevatain.action.ActionBindings;
import laevatain.component.ARXButton;
import laevatain.component.ARXDialog;
import laevatain.component.ARXCheckBox;
import laevatain.component.ARXCheckBoxMenuItem;
import laevatain.component.ARXContextMenu;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXMenu;
import laevatain.component.ARXMenuItem;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXSplitPane;
import laevatain.component.ARXToast;
import laevatain.preference.Icons;
import laevatain.preference.Preferences;
import laevatain.preference.Theme;
import laevatain.task.Task;
import laevatain.task.TaskContext;
import laevatain.task.TaskGroup;
import laevatain.task.TaskRegistry;
import laevatain.task.TaskState;
import laevatain.task.VirtualThreadPool;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.action.ActionId;
import tuatha.de.danaan.action.ActionSurface;
import tuatha.de.danaan.file.FileBrowser;
import tuatha.de.danaan.file.FileOperations;
import tuatha.de.danaan.file.ui.FileManagerPanel;
import tuatha.de.danaan.launcher.LauncherWindow;
import tuatha.de.danaan.media.DanbooruImporter;
import tuatha.de.danaan.media.Folder;
import tuatha.de.danaan.media.LibraryStats;
import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.media.PhotoFilter;
import tuatha.de.danaan.media.PhotoFilter.SortOrder;
import tuatha.de.danaan.media.scan.LibraryScanner;
import tuatha.de.danaan.media.store.Archives;
import tuatha.de.danaan.media.store.ImageHashes;
import tuatha.de.danaan.media.store.Library;
import tuatha.de.danaan.media.store.LibraryTasks;
import tuatha.de.danaan.media.ui.DanbooruDialog;
import tuatha.de.danaan.media.ui.PhotoDeleteDialog;
import tuatha.de.danaan.media.ui.PhotoGrid;
import tuatha.de.danaan.media.ui.AiEditDialog;
import tuatha.de.danaan.media.ui.PhotoInspector;
import tuatha.de.danaan.media.ui.ScanFoldersDialog;
import tuatha.de.danaan.media.ui.Sidebar;
import tuatha.de.danaan.media.ui.TagManager;
import tuatha.de.danaan.media.ui.TagPicker;
import tuatha.de.danaan.media.ui.ThumbnailCache;
import tuatha.de.danaan.media.ui.ViewerListener;
import tuatha.de.danaan.media.ui.ViewerWindow;
import tuatha.de.danaan.setting.ConsoleSettings;
import tuatha.de.danaan.setting.DanbooruSettings;
import tuatha.de.danaan.setting.LibrarySettings;
import tuatha.de.danaan.setting.WindowSettings;
import tuatha.de.danaan.setting.ui.SettingsPanel;
import tuatha.de.danaan.showcase.ShowcasePanel;
import tuatha.de.danaan.sync.GitSyncService;
import tuatha.de.danaan.sync.ui.GitManagementPanel;
import tuatha.de.danaan.task.ui.TasksPanel;
import tuatha.de.danaan.terminal.ui.ConsolePanel;
import tuatha.de.danaan.terminal.ui.TerminalFonts;
import tuatha.de.danaan.util.PathUtil;

/**
 * The main application window.
 */
public final class MainWindow extends JFrame {
    private static final KeyStroke ESCAPE = KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0);

    private static final String EMPTY_ACTIVITY = "empty";

    /** How many thumbnails of the visible page are decoded before its first paint. */
    private static final int THUMBNAIL_WARMUP = 36;

    /**
     * Window icon plate and glyph shades. The light plate holds a dark glyph, which stays readable
     * on the light title bar Windows gives Java frames even when the application is in dark mode,
     * and on a dark title bar or task bar as well.
     */
    private static final Color WINDOW_ICON_PLATE = new Color(0xF7F8FA);

    private static final Color WINDOW_ICON_BORDER = new Color(0xDDE3EA);

    private static final Color WINDOW_ICON_GLYPH = new Color(0x243043);

    private final Library library;

    /** Serialises UI-originated catalog work off the EDT and delivers results back to it. */
    private final LibraryTasks tasks;

    private final LibraryScanner scanner;

    private final ThumbnailCache cache;

    private final PhotoGrid grid;

    private final Sidebar sidebar = new Sidebar();

    private final PhotoInspector inspector;

    private final ARXSearchField search;

    /**
     * The order applied to the whole view. In the folder view each folder header shows - and
     * changes - its own saved sort, and that order also becomes this value for the selected folder.
     */
    private SortOrder viewSort = preferredSort();

    private final JSlider zoom = new JSlider(120, 220, 170);

    private final JLabel statusMessage = new ARXLabel("準備完了").font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private final JLabel statusCount = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private final JLabel selectionFileName = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private final JLabel selectionInfo = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);

    private final JProgressBar progress = new JProgressBar();

    /** The current Danbooru collection, tracked as a cancellable task group. */
    private TaskGroup danbooruTask;

    /** The result message of the current collection, shown in its completion toast. */
    private final AtomicReference<String> danbooruSummary = new AtomicReference<>("");

    /**
     * Image kept during one Danbooru collection, with the data needed to choose the larger copy.
     */
    private record CollectedImage(DanbooruImporter.Post post, Path file, long hash, long pixels, long bytes) {
    }

    /** Pending collections live in settings so they survive a restart. */

    private final CardLayout centerCards = new CardLayout();

    private final JPanel center = new ARXPanel(centerCards);

    private final JLabel welcomePath = new ARXLabel().font(Theme.font(Font.PLAIN, 10)).color(Theme.FAINT).alignmentX(CENTER_ALIGNMENT);

    private final ARXCheckBoxMenuItem inspectorItem = new ARXCheckBoxMenuItem("インスペクター", true);

    /** The library activity's menu, moved into its window while that activity is detached. */
    private JMenu libraryMenu;

    /** The console activity's menu, moved into its window while that activity is detached. */
    private JMenu consoleMenu;

    private ScanFoldersDialog scanFoldersDialog;

    /** The overlay confirmation currently shown for a photo deletion, if any. */
    private ARXDialog photoDeleteConfirmation;

    private JPanel panes;

    private SettingsPanel settingsPanel;

    private LauncherWindow launcher;

    private FileManagerPanel fileManager;

    private ConsolePanel consolePanel;

    private GitManagementPanel gitPanel;

    private TasksPanel tasksPanel;

    private ActivityButton activeActivity;

    private javax.swing.JSplitPane split;

    /** Development inspector owned by this window, created on demand. */
    private FlatInspector uiInspector;

    private javax.swing.JSplitPane sidebarSplit;

    /**
     * Read before the split pane fires initial layout events that would overwrite the preference.
     */
    private int sidebarDivider;

    private final Timer refreshTimer;

    /** Keeps {@link #uiHeartbeat} fresh for the watchdog; stopped on shutdown. */
    private final Timer heartbeat;

    /**
     * Loads and sorts the catalog off the event dispatch thread. Two threads let a search refresh
     * start while an unrelated full refresh (a finished scan, a sort change) is still running; the
     * generation counter below discards whichever result the user has already superseded.
     */
    private final ExecutorService refresher = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "danaan-refresh");
        thread.setDaemon(true);
        return thread;
    });

    private long refreshGeneration;

    /** Everything a background refresh needs to hand back to the event dispatch thread. */
    private record RefreshData(LibraryStats stats, List<Photo> photos, List<Folder> visibleFolders, Sidebar.Mode mode, long folderId, PhotoGrid.GroupMode grouping, List<Folder> sections, SortOrder order, boolean fallback, boolean hasFolders, Map<Long, Long> playbackPositions) {
    }

    private Sidebar.Mode mode = Sidebar.Mode.ALL;

    private long folderId = -1;

    private Photo inspectorPhoto;

    private ViewerWindow viewer;

    private boolean refreshScheduled;

    private boolean shuttingDown;

    private final KeyboardFocusManager keyboard = KeyboardFocusManager.getCurrentKeyboardFocusManager();

    private final KeyEventDispatcher minimizeShortcut = this::minimizeOnEscape;

    private volatile long uiHeartbeat = System.nanoTime();

    private volatile boolean uiWatchdogRunning = true;

    private boolean scrollToSelectedFolder;

    /** Tag identifiers selected in the toolbar filter; empty means no tag restriction. */
    private final List<Long> selectedTagIds = new ArrayList<>();

    private ARXButton tagFilterButton;

    private ARXButton videoFilterButton;

    /** Toolbar toggle for the photo details panel docked on the right of the split view. */
    private ARXButton inspectorButton;

    /** Whether the grid is restricted to playable video files. */
    private boolean videosOnly = WindowSettings.get().videosOnly.get();

    public MainWindow(Library library, LibraryScanner scanner) {
        super("ToyBox");
        setIconImages(AppIcon.applicationImages());
        this.library = library;
        this.tasks = new LibraryTasks(library, SwingUtilities::invokeLater);
        tasks.setErrorHandler(error -> JOptionPane
                .showMessageDialog(this, "ライブラリ操作に失敗しました: " + error.getMessage(), "ToyBox", JOptionPane.ERROR_MESSAGE));
        this.scanner = scanner;
        this.cache = new ThumbnailCache(library);
        this.inspector = new PhotoInspector(cache);
        this.grid = new PhotoGrid(cache);
        // Use the field's default search glyph so the toolbar and the settings panel match in size.
        this.search = new ARXSearchField("検索", null);
        search.setPreferredSize(new Dimension(300, 31));
        search.setMaximumSize(new Dimension(360, 31));
        search.onTextChanged(this::scheduleRefresh);
        setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        setMinimumSize(new Dimension(980, 640));
        refreshTimer = new Timer(320, event -> {
            refreshScheduled = false;
            refreshAll();
        });
        refreshTimer.setRepeats(false);
        heartbeat = new Timer(500, event -> uiHeartbeat = System.nanoTime());
        heartbeat.start();
        Thread watchdog = new Thread(this::watchUiResponsiveness, "danaan-ui-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        buildUi();
        restorePreferences();
        restoreActivities();
        wireActions();
        scanner.addListener(new LibraryScanner.Listener() {
            @Override
            public void onStateChanged(LibraryScanner.State state) {
                SwingUtilities.invokeLater(() -> applyState(state));
            }

            @Override
            public void onLibraryChanged() {
                cache.retryMissing();
                // The scanner notifies once per folder. The refresh runs on a background thread and
                // the 320 ms debounce coalesces those notifications into a few updates per second,
                // so the grid grows progressively without overloading the UI.
                SwingUtilities.invokeLater(MainWindow.this::scheduleRefresh);
            }
        });
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                shutdown();
            }
        });
        installApplicationActions(this);
        installLibraryActions();
        applyState(scanner.state());
        // The first refresh is started by restoreViewSelection() once the saved mode and folder
        // are known, so the grid never shows the first folder before jumping to the last one.
        restoreViewSelection();
        resumeDanbooruQueue();
        InspectorSupport.register(this);
        keyboard.addKeyEventDispatcher(minimizeShortcut);
    }

    private void buildUi() {
        setLayout(new MigLayout("insets 0, gap 0, hideMode 3"));
        JPanel main = new ARXPanel(new MigLayout("insets 0, gap 0, hideMode 3")).background(Theme.SIDEBAR);
        main.add(toolbar(), "dock north, growx");
        JScrollPane scroll = new ARXScrollPane(grid);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setBackground(Theme.SIDEBAR);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(42);
        JPanel content = new ARXPanel(new MigLayout("insets 0, hideMode 3")).background(Theme.SIDEBAR);
        center.setBackground(Theme.SIDEBAR);
        content.add(scroll, "grow, push");
        center.add(content, "grid");
        center.add(welcome(), "welcome");
        inspector.setMinimumSize(new Dimension(280, 320));
        split = new ARXSplitPane(javax.swing.JSplitPane.HORIZONTAL_SPLIT, center, inspector).lineDivider();
        split.setBackground(Theme.SIDEBAR);
        split.setBorder(BorderFactory.createEmptyBorder());
        split.setDividerSize(1);
        split.setResizeWeight(1.0);
        split.setContinuousLayout(true);
        main.add(split, "grow, push");
        main.add(statusBar(), "dock south, growx");
        sidebar.setMinimumSize(new Dimension(180, 0));
        main.setMinimumSize(new Dimension(420, 0));
        sidebarSplit = new ARXSplitPane(javax.swing.JSplitPane.HORIZONTAL_SPLIT, sidebar, main).lineDivider();
        sidebarSplit.setBackground(Theme.SIDEBAR);
        sidebarSplit.setBorder(BorderFactory.createEmptyBorder());
        sidebarSplit.setDividerSize(5);
        sidebarSplit.setResizeWeight(0.0);
        sidebarSplit.setContinuousLayout(true);
        sidebarDivider = Math.max(180, WindowSettings.sidebarDivider());
        sidebarSplit.setDividerLocation(sidebarDivider);
        sidebarSplit.addPropertyChangeListener(javax.swing.JSplitPane.DIVIDER_LOCATION_PROPERTY, event -> {
            if (sidebarSplit.isShowing()) {
                syncSidebarDivider(sidebarSplit.getDividerLocation());
            }
        });
        panes = new ARXPanel(new CardLayout());
        ARXLabel empty = new ARXLabel(I.translate("All panels are open in separate windows."));
        empty.setHorizontalAlignment(SwingConstants.CENTER);
        empty.setForeground(Theme.MUTED);
        panes.add(empty, EMPTY_ACTIVITY);
        settingsPanel = new SettingsPanel(new SettingsPanel.Listener() {
            @Override
            public void onFontChanged(float ratio) {
                Theme.scaleFonts(MainWindow.this, ratio);
                for (ActivityButton activity : activityButtons) {
                    if (activity.detachedWindow != null) {
                        Theme.scaleFonts(activity.detachedWindow, ratio);
                    }
                }
                if (fileManager != null) {
                    fileManager.applyListSettings();
                }
                repaint();
            }

            @Override
            public void onFileListFontChanged() {
                if (fileManager != null) {
                    fileManager.applyListSettings();
                }
            }

            @Override
            public void onFileListRowHeightChanged() {
                if (fileManager != null) {
                    fileManager.applyListSettings();
                }
            }

            @Override
            public void onHiddenFilesChanged() {
                if (fileManager != null) {
                    fileManager.refresh();
                }
            }

            @Override
            public void onSizeUnitsChanged() {
                if (fileManager != null) {
                    fileManager.refresh();
                }
                repaint();
            }

            @Override
            public void onUiInspectorChanged(boolean enabled) {
                applyUiInspector(enabled);
            }

            @Override
            public void onThemeChanged() {
                applyThemeUi();
            }

            @Override
            public void onManageFolders() {
                openScanFolders(activityWindow(settingsPanel));
            }

            @Override
            public void onGitManagement() {
                gitPanel.showHistory();
                switchPane("git");
            }
        });
        fileManager = new FileManagerPanel(new FileManagerPanel.Listener() {
            @Override
            public void openMedia(List<Path> paths, int start) {
                openMediaFiles(paths, start);
            }

            @Override
            public void filesChanged() {
                scanner.scanAll();
            }

            @Override
            public void dividerMoved(int location) {
                syncSidebarDivider(location);
            }

            @Override
            public void openTerminal(Path directory) {
                consolePanel.ensureOpen();
                consolePanel.open(directory);
                switchPane("console");
            }
        });
        fileManager.setDividerLocation(sidebarDivider);
        consolePanel = new ConsolePanel(this::consoleDirectory, () -> switchPane("console"));
        gitPanel = new GitManagementPanel(() -> switchPane("settings"));
        tasksPanel = new TasksPanel();
        add(panes, "grow, push");
        add(activityBar(), "dock west, growy");
        consolePanel.onUnreadChanged(unread -> setActivityUnread("console", unread));
        gitPanel.onUnreadChanged(unread -> setActivityUnread("git", unread));
        TaskRegistry.global().onChanged(tasks -> setActivityCount("tasks", TaskRegistry.global().activeCount()));
        setJMenuBar(menuBar());
        // Apply the saved visibility before the window is shown. Doing it in start() let a hidden
        // inspector appear for one frame and then disappear once the scanner had started.
        setInspectorVisible(WindowSettings.get().inspectorVisible.get());
    }

    /** Enables or disables both development inspectors for this window. */
    private void applyUiInspector(boolean enabled) {
        if (enabled) {
            if (uiInspector == null) {
                uiInspector = new FlatInspector(getRootPane());
            }
            uiInspector.setEnabled(true);
        } else {
            if (uiInspector != null) {
                uiInspector.setEnabled(false);
            }
        }
    }

    /** Ctrl+Shift+X works even while the inspector's glass pane swallows mouse events. */
    private void toggleUiInspector() {
        if (!WindowSettings.uiInspectorEnabled()) {
            return;
        }
        applyUiInspector(uiInspector == null || !uiInspector.isEnabled());
    }

    private final List<ActivityButton> activityButtons = new ArrayList<>();

    /** The VS Code-style strip on the far left which switches between the main panes. */
    private JComponent activityBar() {
        ARXFlexPanel bar = new ARXFlexPanel().vertical().gap(0);
        bar.setBackground(Theme.SIDEBAR);
        bar.setOpaque(true);
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 0, 1, Theme.BORDER));
        bar.setPreferredSize(new Dimension(48, 0));
        bar.add(Box.createVerticalStrut(8));
        activityButtons.add(new ActivityButton("files", Icons.folder(20, Theme.MUTED), "ファイル", fileManager));
        activityButtons.add(new ActivityButton("console", Icons.of("mdi:console", 20, Theme.MUTED), "コンソール", consolePanel));
        activityButtons.add(new ActivityButton("viewer", Icons.image(20, Theme.MUTED), "ライブラリ", sidebarSplit));
        activityButtons.add(new ActivityButton("git", Icons.of("mdi:source-branch", 20, Theme.MUTED), "Git管理", gitPanel));
        activityButtons.add(new ActivityButton("tasks", Icons.clock(20, Theme.MUTED), I.translate("Tasks").get(), tasksPanel));
        activityButtons.add(new ActivityButton("settings", Icons.settings(20, Theme.MUTED), "設定", settingsPanel));
        activityButtons.add(new ActivityButton("showcase", Icons.of("mdi:monitor", 20, Theme.MUTED), "UI ショーケース", new ShowcasePanel()));
        for (ActivityButton button : activityButtons) {
            panes.add(button.panel, button.id);
            bar.add(button);
        }
        bar.spacer();
        return bar;
    }

    private void switchPane(String id) {
        ActivityButton activity = activity(id);
        if (activity.detachedWindow != null) {
            bringToFront(activity.detachedWindow);
            showActivity(id);
        } else {
            showDockedActivity(activity);
            if (isShowing()) {
                bringToFront(this);
            }
        }
    }

    private ActivityButton activity(String id) {
        return activityButtons.stream().filter(button -> button.id.equals(id)).findFirst().orElseThrow();
    }

    private void restoreActivities() {
        Map<String, Rectangle> saved = WindowSettings.get().detachedWindowBounds();
        for (ActivityButton activity : activityButtons) {
            Rectangle bounds = saved.get(activity.id);
            if (bounds != null) {
                createDetachedWindow(activity, bounds);
            }
        }
        String selected = WindowSettings.activity();
        showDockedActivity(activityButtons.stream().filter(button -> button.detachedWindow == null && button.id.equals(selected))
                .findFirst().orElseGet(this::defaultDockedActivity));
    }

    private ActivityButton defaultDockedActivity() {
        ActivityButton viewer = activity("viewer");
        return viewer.detachedWindow == null ? viewer : activityButtons.stream()
                .filter(button -> button.detachedWindow == null).findFirst().orElse(null);
    }

    private void showDockedActivity(ActivityButton activity) {
        if (activeActivity != null && "console".equals(activeActivity.id)
                && activeActivity != activity && activeActivity.detachedWindow == null) {
            consolePanel.deactivate();
        }
        activeActivity = activity;
        setIconImages(activity == null ? AppIcon.applicationImages() : windowImages(activity.icon));
        String id = activity == null ? EMPTY_ACTIVITY : activity.id;
        ((CardLayout) panes.getLayout()).show(panes, id);
        for (ActivityButton button : activityButtons) {
            button.setSelected(button == activity);
        }
        if (activity != null) {
            WindowSettings.activity(id);
            showActivity(id);
        }
        updateWindowTitle();
        panes.revalidate();
        panes.repaint();
    }

    private void showActivity(String id) {
        if ("console".equals(id)) {
            consolePanel.ensureOpen();
        }
        if ("git".equals(id)) {
            gitPanel.onShown();
        }
    }

    private void detachActivity(ActivityButton activity) {
        if (shuttingDown) {
            return;
        }
        if (activity.detachedWindow != null) {
            switchPane(activity.id);
            return;
        }
        createDetachedWindow(activity, null);
        if (activeActivity == activity) {
            showDockedActivity(defaultDockedActivity());
        }
        showDetachedActivity(activity);
    }

    private void createDetachedWindow(ActivityButton activity, Rectangle savedBounds) {
        GraphicsDevice display = savedBounds == null ? null : screenShowing(savedBounds);
        GraphicsConfiguration screen = display == null ? getGraphicsConfiguration() : display.getDefaultConfiguration();
        JFrame window = new JFrame(activity.caption, screen);
        window.setIconImages(windowImages(activity.icon));
        window.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        window.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                if (activity.detachedWindow == window) {
                    reattachActivity(activity);
                }
            }
        });
        installApplicationActions(window);
        JMenuBar applicationMenu = new JMenuBar();
        applicationMenu.add(toyboxMenu());
        JMenu activityMenu = activityMenu(activity.id);
        if (activityMenu != null) {
            getJMenuBar().remove(activityMenu);
            applicationMenu.add(activityMenu);
        }
        window.setJMenuBar(applicationMenu);
        activity.detachedWindow = window;
        activity.setToolTipText(I.translate("{0} (separate window)", activity.caption).get());
        window.add(activity.panel);
        // CardLayout hides inactive cards; the same panel must become visible in its new host.
        activity.panel.setVisible(true);
        Rectangle usable = usableBounds(screen.getDevice());
        int width = savedBounds == null ? Math.max(720, getWidth() * 4 / 5) : savedBounds.width;
        int height = savedBounds == null ? Math.max(500, getHeight() * 4 / 5) : savedBounds.height;
        window.setSize(Math.min(width, usable.width), Math.min(height, usable.height));
        if (display == null) {
            window.setLocationRelativeTo(this);
        } else {
            window.setLocation(Math.clamp(savedBounds.x, usable.x, usable.x + usable.width - window.getWidth()),
                    Math.clamp(savedBounds.y, usable.y, usable.y + usable.height - window.getHeight()));
        }
        window.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentMoved(ComponentEvent event) {
                saveDetachedBounds(activity, window);
            }

            @Override
            public void componentResized(ComponentEvent event) {
                saveDetachedBounds(activity, window);
            }
        });
    }

    private void showDetachedActivity(ActivityButton activity) {
        JFrame window = activity.detachedWindow;
        window.setVisible(true);
        saveDetachedBounds(activity, window);
        showActivity(activity.id);
    }

    /** The named activity's glyph as native-sized window icons, or the app icon when unknown. */
    private List<Image> activityImages(String id) {
        for (ActivityButton activity : activityButtons) {
            if (activity.id.equals(id)) {
                return windowImages(activity.icon);
            }
        }
        return AppIcon.applicationImages();
    }

    /**
     * Renders an activity glyph at the sizes a window manager asks for, so the taskbar and title bar
     * show the activity's own icon instead of the application's.
     */
    private static List<Image> windowImages(javax.swing.Icon icon) {
        int[] sizes = {16, 20, 32, 48, 128};
        List<Image> images = new ArrayList<>(sizes.length);
        for (int size : sizes) {
            images.add(windowImage(icon, size));
        }
        return images;
    }

    /**
     * Draws one activity glyph on a small contrast plate at an exact native pixel size. The plate
     * and glyph keep fixed shades instead of {@link Theme} colours: the title bar and task bar
     * belong to the operating system, which can stay light while the application switches to dark
     * mode. A themed glyph turns pale in dark mode and then disappears on that light chrome, while
     * a dark glyph on a light plate reads on either one. The glyph nearly fills the plate so the
     * icon keeps the weight it had when it was a bare glyph.
     */
    private static BufferedImage windowImage(javax.swing.Icon icon, int size) {
        BufferedImage image = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = image.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            int arc = Math.max(3, Math.round(size * 0.22f));
            graphics.setColor(WINDOW_ICON_PLATE);
            graphics.fillRoundRect(0, 0, size, size, arc, arc);
            graphics.setColor(WINDOW_ICON_BORDER);
            graphics.setStroke(new BasicStroke(1f));
            graphics.drawRoundRect(0, 0, size - 1, size - 1, arc, arc);
            int glyph = Math.max(1, Math.round(size * 0.9f));
            int offset = (size - glyph) / 2;
            Graphics2D scaled = (Graphics2D) graphics.create();
            try {
                scaled.translate(offset, offset);
                scaled.scale(glyph / (double) Math.max(1, icon.getIconWidth()),
                        glyph / (double) Math.max(1, icon.getIconHeight()));
                if (icon instanceof FlatSVGIcon svg) {
                    // Copy before retinting: the toolbar glyph keeps its themed colour.
                    FlatSVGIcon tinted = new FlatSVGIcon(svg);
                    tinted.setColorFilter(new FlatSVGIcon.ColorFilter(ignored -> WINDOW_ICON_GLYPH));
                    tinted.paintIcon(null, scaled, 0, 0);
                } else {
                    icon.paintIcon(null, scaled, 0, 0);
                }
            } finally {
                scaled.dispose();
            }
        } finally {
            graphics.dispose();
        }
        return image;
    }

    private void saveDetachedBounds(ActivityButton activity, JFrame window) {
        if (!shuttingDown && activity.detachedWindow == window && window.isShowing() && (window.getExtendedState() & ICONIFIED) == 0) {
            WindowSettings.get().rememberDetachedWindow(activity.id, window.getBounds());
        }
    }

    private void reattachActivity(ActivityButton activity) {
        JFrame window = activity.detachedWindow;
        if (shuttingDown || window == null) {
            return;
        }
        activity.detachedWindow = null;
        WindowSettings.get().rememberDetachedWindow(activity.id, null);
        activity.setToolTipText(activity.caption);
        panes.add(activity.panel, activity.id);
        JMenu activityMenu = activityMenu(activity.id);
        if (activityMenu != null) {
            restoreActivityMenu(activityMenu);
        }
        window.dispose();
        if (activeActivity == null) {
            showDockedActivity(activity);
            return;
        }
        if ("console".equals(activity.id)) {
            consolePanel.deactivate();
        }
        panes.revalidate();
        panes.repaint();
    }

    private static void bringToFront(JFrame window) {
        int state = window.getExtendedState();
        if ((state & JFrame.ICONIFIED) != 0) {
            window.setExtendedState(state & ~JFrame.ICONIFIED);
        }
        if (!window.isFocused()) {
            window.toFront();
        }
    }

    private JFrame activityWindow(JComponent panel) {
        return SwingUtilities.getWindowAncestor(panel) instanceof JFrame window ? window : this;
    }

    /** Marks one activity button with the unread notification dot. */
    private void setActivityUnread(String id, boolean unread) {
        for (ActivityButton button : activityButtons) {
            if (button.id.equals(id)) {
                button.setUnread(unread);
                return;
            }
        }
    }

    /** Marks one activity button with the number of running tasks. */
    private void setActivityCount(String id, int count) {
        for (ActivityButton button : activityButtons) {
            if (button.id.equals(id)) {
                button.setCount(count);
                return;
            }
        }
    }

    /**
     * The title is the active activity's name instead of the application name and a description.
     */
    private void updateWindowTitle() {
        if (activeActivity == null) {
            setTitle("ToyBox");
        } else {
            setTitle(activeActivity.caption);
        }
    }

    /** The folder a new console starts in: the active file manager folder, else the home folder. */
    private Path consoleDirectory() {
        Path directory = fileManager == null ? null : fileManager.terminalDirectory();
        return directory != null ? directory : Path.of(System.getProperty("user.home"));
    }

    private void syncSidebarDivider(int location) {
        if (location > 0 && location != sidebarDivider) {
            sidebarDivider = location;
            WindowSettings.sidebarDivider(location);
            if (sidebarSplit.getDividerLocation() != location) {
                sidebarSplit.setDividerLocation(location);
            }
            fileManager.setDividerLocation(location);
        }
    }

    private final class ActivityButton extends JPanel {
        private final String id;

        private final String caption;

        private final JComponent panel;

        /** The activity glyph, reused as the icon of its detached window. */
        private final javax.swing.Icon icon;

        private JFrame detachedWindow;

        private boolean selected;

        private boolean hovered;

        private boolean unread;

        private int count;

        ActivityButton(String id, javax.swing.Icon icon, String caption, JComponent panel) {
            this.id = id;
            this.caption = caption;
            this.panel = panel;
            this.icon = icon;
            setOpaque(true);
            // A fixed square target keeps the icon centred whatever the font size is. MigLayout
            // scales unit-less insets with the base font, so padding here moved the icon instead.
            setLayout(new MigLayout("insets 0, hideMode 3"));
            Dimension size = new Dimension(48, 48);
            setPreferredSize(size);
            setMinimumSize(size);
            setMaximumSize(size);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setToolTipText(caption);
            setComponentPopupMenu(ARXContextMenu.of(menu -> {
                if (detachedWindow == null) {
                    menu.menu(I.translate("Open in a separate window")).action(() -> detachActivity(this));
                } else {
                    menu.menu(I.translate("Return to the main window")).action(() -> reattachActivity(this));
                }
            }));
            ARXLabel glyph = new ARXLabel(icon);
            glyph.setInheritsPopupMenu(true);
            add(glyph, "push, align center");
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    if (SwingUtilities.isLeftMouseButton(event)) {
                        switchPane(id);
                    } else if (event.getButton() == MouseEvent.BUTTON2) {
                        detachActivity(ActivityButton.this);
                    }
                }

                @Override
                public void mouseEntered(MouseEvent event) {
                    hovered = true;
                    paintState();
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    hovered = false;
                    paintState();
                }
            });
        }

        void setSelected(boolean value) {
            selected = value;
            paintState();
        }

        void setUnread(boolean value) {
            if (unread != value) {
                unread = value;
                repaint();
            }
        }

        void setCount(int value) {
            if (count != value) {
                count = value;
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            if (selected) {
                graphics.setColor(Theme.ACCENT);
                graphics.fillRect(0, 0, 3, getHeight());
            }
        }

        @Override
        protected void paintChildren(Graphics graphics) {
            super.paintChildren(graphics);
            if (!unread && count == 0) {
                return;
            }
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                if (count > 0) {
                    String text = count > 99 ? "99+" : Integer.toString(count);
                    g.setFont(TerminalFonts.font().deriveFont(Font.BOLD, Theme.font(Font.BOLD, 8).getSize())
                            .deriveFont(Map.of(TextAttribute.WEIGHT, TextAttribute.WEIGHT_EXTRABOLD)));
                    FontMetrics metrics = g.getFontMetrics();
                    int textWidth = metrics.stringWidth(text);
                    int diameter = Math.max(UIScale.scale(16), textWidth + 2 * UIScale.scale(4));
                    int x = getWidth() - diameter - UIScale.scale(2);
                    int y = UIScale.scale(2);
                    g.setColor(Theme.DANGER);
                    g.fillOval(x, y, diameter, diameter);
                    g.setColor(Color.WHITE);
                    g.drawString(text, x + (diameter - textWidth) / 2,
                            y + (diameter - metrics.getHeight()) / 2 + metrics.getAscent());
                }
                if (!unread) {
                    return;
                }
                int dot = UIScale.scale(5);
                int ring = UIScale.scale(2);
                int maxX = Math.max(ring, getWidth() - dot - ring);
                int maxY = Math.max(ring, getHeight() - dot - ring);
                int x = Math.min(Math.max(getWidth() / 2 + UIScale.scale(5), ring), maxX);
                int y = Math.min(Math.max(getHeight() / 2 - UIScale.scale(5) - dot, ring), maxY);
                g.setColor(getBackground());
                g.fillOval(x - ring, y - ring, dot + ring * 2, dot + ring * 2);
                g.setColor(Theme.DANGER);
                g.fillOval(x, y, dot, dot);
            } finally {
                g.dispose();
            }
        }

        private void paintState() {
            setBackground(selected ? Theme.ACCENT_SOFT : hovered ? Theme.HOVER : Theme.SIDEBAR);
            repaint();
        }
    }

    private JComponent toolbar() {
        JPanel bar = new ARXPanel(new MigLayout("insets 7 12 7 14, gap 0, hideMode 3"));
        bar.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        bar.setBackground(Theme.SIDEBAR);
        ARXButton add = new ARXButton("フォルダを追加", Icons.folder(16, Theme.MUTED), ARXButton.Variant.SECONDARY, this::openScanFolders);
        add.setFont(Theme.font(Font.PLAIN, 12));
        bar.add(add);
        bar.add(Box.createHorizontalStrut(6));
        ARXButton rescan = new ARXButton("再スキャン", Icons.refresh(), ARXButton.Variant.SECONDARY, () -> {
            scanner.scanAll();
            statusMessage.setText("再スキャンを開始しました");
        });
        rescan.setFont(Theme.font(Font.PLAIN, 12));
        rescan.setToolTipText("すべてのフォルダを再スキャン (F5)");
        bar.add(rescan);
        bar.add(Box.createHorizontalStrut(14));
        ARXButton danbooru = new ARXButton("Danbooru", Icons.image(15, Theme.MUTED), ARXButton.Variant.SECONDARY, () -> openDanbooru(null));
        danbooru.setFont(Theme.font(Font.PLAIN, 12));
        danbooru.setToolTipText("タグを指定して Danbooru の画像を 30 枚取得します");
        bar.add(danbooru);
        bar.add(Box.createHorizontalStrut(14));
        bar.add(search);
        bar.add(Box.createHorizontalStrut(6));
        tagFilterButton = new ARXButton("タグ", Icons.tag(), ARXButton.Variant.SECONDARY, this::showTagFilter);
        tagFilterButton.setFont(Theme.font(Font.PLAIN, 12));
        tagFilterButton.setToolTipText("タグで絞り込む");
        bar.add(tagFilterButton);
        bar.add(Box.createHorizontalStrut(6));
        videoFilterButton = new ARXButton("動画", Icons.play(), ARXButton.Variant.SECONDARY, this::toggleVideosOnly);
        videoFilterButton.setFont(Theme.font(Font.PLAIN, 12));
        videoFilterButton.setToolTipText("動画だけを表示する");
        updateVideoFilterButton();
        bar.add(videoFilterButton);
        bar.add(Box.createHorizontalGlue(), "pushx, growx");
        bar.add(Box.createHorizontalStrut(14));
        zoom.setOpaque(false);
        zoom.setPreferredSize(new Dimension(118, 31));
        zoom.setMaximumSize(new Dimension(130, 31));
        zoom.setToolTipText("サムネイルサイズ");
        zoom.addChangeListener(event -> {
            grid.setThumbSize(zoom.getValue());
            zoom.setToolTipText("サムネイルサイズ: " + zoom.getValue() + " px");
        });
        bar.add(zoom);
        bar.add(Box.createHorizontalStrut(8));
        ARXButton slideshow = new ARXButton("スライドショー", Icons.play(13, Theme.MUTED), ARXButton.Variant.SECONDARY, this::openSlideshow);
        slideshow.setFont(Theme.font(Font.PLAIN, 12));
        bar.add(slideshow);
        bar.add(Box.createHorizontalStrut(6));
        ARXButton aiEdit = new ARXButton("AI編集", Icons.pencil(13, Theme.MUTED), ARXButton.Variant.SECONDARY, this::aiEditSelected);
        aiEdit.setFont(Theme.font(Font.PLAIN, 12));
        aiEdit.setToolTipText("選択した写真をAIで編集する");
        bar.add(aiEdit);
        bar.add(Box.createHorizontalStrut(6));
        inspectorButton = new ARXButton("情報", Icons.of("mdi:information", 15, Theme.MUTED), ARXButton.Variant.SECONDARY, this::toggleInspector);
        inspectorButton.setFont(Theme.font(Font.PLAIN, 12));
        inspectorButton.setToolTipText(I.translate(ActionId.SHOW_INSPECTOR.label()));
        inspectorButton.setSelected(WindowSettings.get().inspectorVisible.get());
        bar.add(inspectorButton);
        return bar;
    }

    /** Asks for one tag and a count, then collects pictures in the background. */
    /** Resumes a collection interrupted by a restart, then any queued collections. */
    private void resumeDanbooruQueue() {
        SwingUtilities.invokeLater(() -> {
            DanbooruSettings.Queued current = DanbooruSettings.active();
            if (current == null) {
                current = DanbooruSettings.dequeue();
            }
            if (current == null) {
                return;
            }
            DanbooruSettings.rememberTag(current.tag());
            startDanbooruJob(new DanbooruDialog.Request(current.tag(),
                    DanbooruImporter.Rating.fromCode(current.ratingCode()), current.count(), false),
                    danbooruTarget(current.tag()));
        });
    }

    /** Builds the destination folder for one collection tag. */
    private static Path danbooruTarget(String tag) {
        String configured = DanbooruSettings.get().libraryFolder.get();
        Path root = Path.of(configured == null || configured.isBlank()
                ? Path.of(System.getProperty("user.home"), "Pictures").toString() : configured);
        return root.resolve("danbooru").resolve(DanbooruImporter.safeTag(tag));
    }

    private void openDanbooru(String initialTag) {
        String configured = DanbooruSettings.get().libraryFolder.get();
        if (configured == null || configured.isBlank()) {
            statusMessage.setText("Danbooru の保存先フォルダを設定してください");
            return;
        }
        Path root = Path.of(configured);
        DanbooruDialog.show(sidebarSplit, root, initialTag, request -> {
            Path danbooruRoot = root.resolve("danbooru");
            Path target = danbooruRoot.resolve(DanbooruImporter.safeTag(request.tag()));
            if (!target.startsWith(danbooruRoot)) {
                statusMessage.setText("タグ名を確認してください");
                return;
            }
            DanbooruSettings.rememberTag(request.tag());
            if (isDanbooruRunning()) {
                DanbooruSettings.enqueue(request.tag(), request.rating().code(), request.count());
                new ARXToast(this).show(ARXToast.Severity.INFO, "Danbooru",
                        "「" + request.tag() + "」をキューに追加しました（" + DanbooruSettings.queued().size() + " 件待機中）");
                return;
            }
            startDanbooruJob(request, target);
        });
    }

    /** Starts one collection as a task group; only one job runs at a time. */
    private void startDanbooruJob(DanbooruDialog.Request request, Path target) {
        DanbooruSettings.setActive(request.tag(), request.rating().code(), request.count());
        List<DanbooruImporter.Post> posts = new CopyOnWriteArrayList<>();
        List<CollectedImage> kept = new CopyOnWriteArrayList<>();
        Map<Long, String> captions = new ConcurrentHashMap<>();
        int[] duplicates = new int[2];
        danbooruSummary.set("");

        String tag = request.tag();
        TaskGroup group = TaskGroup.of("Danbooru: 「" + tag + "」", plan -> {
            plan.then(Task.run("「" + tag + "」の画像を取得中", context -> searchDanbooru(request, posts, context)));
            plan.then(Task.run("「" + tag + "」の画像をダウンロード中",
                    context -> downloadDanbooru(request, target, posts, kept, duplicates, context)));
            plan.then(Task.run("「" + tag + "」の画像をライブラリに登録中",
                    context -> registerDanbooru(request, target, posts, captions, context)));
            plan.then(Task.run("Danbooru タグを caption に保存中",
                    context -> saveDanbooruCaptions(captions, kept, duplicates, danbooruSummary, context)));
        });
        danbooruTask = group;
        new ARXToast(this).show(group, "「" + request.tag() + "」の画像を取得中");
        VirtualThreadPool.shared().submit(group).onDone(done -> danbooruFinished(done));
    }

    /** @return true while a collection is still running */
    private boolean isDanbooruRunning() {
        return danbooruTask != null && !danbooruTask.isDone();
    }

    /** Returns {newest, oldest} from the post ids actually stored in the library. */
    private long[] danbooruRange(String tag, String ratingCode) {
        List<Integer> ids = library.danbooruPostIds(tag, ratingCode);
        if (ids.isEmpty()) {
            return new long[] {0, 0};
        }
        return new long[] {ids.get(ids.size() - 1), ids.get(0)};
    }

    /** Uses the selected photo's folder name as the initial Danbooru tag. */
    private static String suggestedTag(Photo photo) {
        if (photo == null || photo.folderPath() == null || photo.folderPath().isBlank()) {
            return null;
        }
        Path folder = Path.of(photo.folderPath());
        String name = folder.getFileName() == null ? folder.toString() : folder.getFileName().toString();
        String remembered = DanbooruSettings.originalTag(name);
        if (remembered != null && !remembered.isBlank()) {
            return remembered;
        }
        return name.trim().replaceAll("\\s+", "_");
    }

    /** First phase: finds the posts to download, without cataloguing anything yet. */
    private void searchDanbooru(DanbooruDialog.Request request, List<DanbooruImporter.Post> posts,
            TaskContext context) throws Exception {
        int limit = request.count();
        if (request.resetProgress()) {
            library.clearDanbooruPosts(request.tag(), request.rating().code());
        }
        context.checkCancelled();
        long[] range = danbooruRange(request.tag(), request.rating().code());
        long newest = range[0], oldest = range[1];
        if (newest > 0) {
            context.title("「" + request.tag() + "」の画像を取得中（続き）");
        }
        context.message("レーティング " + request.rating() + " で投稿を検索中…");
        if (newest > 0) {
            posts.addAll(DanbooruImporter.searchAfter(request.tag(), request.rating(), limit, newest,
                    context::isCancelled));
        }
        if (posts.size() < limit && oldest > 0) {
            posts.addAll(DanbooruImporter.search(request.tag(), request.rating(), limit - posts.size(), oldest,
                    context::isCancelled));
        }
        if (posts.isEmpty() && newest == 0) {
            posts.addAll(DanbooruImporter.search(request.tag(), request.rating(), limit, 0, context::isCancelled));
        }
        Set<Integer> seen = new HashSet<>();
        posts.removeIf(post -> !seen.add(post.id()));
        context.checkCancelled();
        if (posts.isEmpty()) {
            context.message("これ以上取得できる画像がありません: " + request.tag());
        }
    }

    /** Second phase: downloads and de-duplicates the images one by one. */
    private void downloadDanbooru(DanbooruDialog.Request request, Path target, List<DanbooruImporter.Post> posts,
            List<CollectedImage> kept, int[] duplicates, TaskContext context) throws Exception {
        int total = Math.min(request.count(), posts.size());
        if (total == 0) {
            context.message("ダウンロードする画像がありません");
            return;
        }
        Files.createDirectories(target);
        context.title("「" + request.tag() + "」の画像をダウンロード中");
        int skipped = 0, replaced = 0;
        for (int index = 0; index < posts.size(); index++) {
            DanbooruImporter.Post post = posts.get(index);
            context.checkCancelled();
            Path file = target.resolve(post.fileName());
            try {
                long pixels = post.storedPixels();
                if (Files.exists(file)) {
                    // Already collected in an earlier run; it is catalogued on the next scan.
                    continue;
                }
                DanbooruImporter.download(post, file, context::isCancelled);
                long hash = ImageHashes.dHash(file);
                long bytes = Files.size(file);
                long existingId = library.findNearDuplicate(target, hash, ImageHashes.DUPLICATE_DISTANCE);
                if (existingId >= 0) {
                    Photo existing = library.photo(existingId).orElse(null);
                    if (existing != null && isBetter(pixels, bytes, existing)) {
                        library.deletePhoto(existingId);
                        Files.deleteIfExists(existing.path());
                        replaced++;
                    } else {
                        Files.deleteIfExists(file);
                        skipped++;
                        continue;
                    }
                }
                CollectedImage twin = findTwin(kept, hash);
                if (twin != null) {
                    if (pixels > twin.pixels() || pixels == twin.pixels() && bytes > twin.bytes()) {
                        Files.deleteIfExists(twin.file());
                        kept.remove(twin);
                        replaced++;
                    } else {
                        Files.deleteIfExists(file);
                        skipped++;
                        continue;
                    }
                }
                kept.add(new CollectedImage(post, file, hash, pixels, bytes));
            } catch (CancellationException cancelled) {
                throw cancelled;
            } catch (Throwable error) {
                System.err.println("Danbooru: post " + post.id() + " を保存できませんでした: " + error);
            } finally {
                context.progress(index + 1, total, kept.size() + " / " + total + " 枚をダウンロード中");
            }
            if (kept.size() >= total) {
                break;
            }
        }
        duplicates[0] = skipped;
        duplicates[1] = replaced;
    }

    /** Third phase: registers the downloaded files in the library. */
    private void registerDanbooru(DanbooruDialog.Request request, Path target, List<DanbooruImporter.Post> posts,
            Map<Long, String> captions, TaskContext context) throws Exception {
        context.title("「" + request.tag() + "」の画像をライブラリに登録中");
        context.progress(100, 100, "ダウンロードした画像をライブラリに登録中…");
        Map<String, DanbooruImporter.Post> byName = new HashMap<>();
        for (DanbooruImporter.Post post : posts) {
            if (Files.exists(target.resolve(post.fileName()))) {
                byName.put(post.fileName(), post);
            }
        }
        Folder folder = scanner.addFolder(target, false);
        awaitScan(folder, context);
        for (Photo photo : library.photos(PhotoFilter.folder(folder.id()))) {
            context.checkCancelled();
            DanbooruImporter.Post post = byName.get(photo.fileName());
            if (post == null) {
                continue;
            }
            captions.put(photo.id(), post.tags());
            library.recordDanbooruPost(photo.id(), post.id(), request.rating().code(), request.tag());
        }
    }

    /** Final phase: writes the tags as captions and reports the result in the task detail. */
    private void saveDanbooruCaptions(Map<Long, String> captions, List<CollectedImage> kept, int[] duplicates,
            AtomicReference<String> summary, TaskContext context) throws Exception {
        context.title("Danbooru タグを caption に保存中");
        context.progress(100, 100, "Danbooru タグを caption に保存中…");
        CompletableFuture<Void> captionsDone = new CompletableFuture<>();
        tasks.setCaptions(captions, () -> {
            refreshAll();
            captionsDone.complete(null);
        });
        while (!captionsDone.isDone()) {
            context.checkCancelled();
            Thread.sleep(25);
        }
        int newCount = kept.size();
        String message;
        if (newCount == 0) {
            message = "新規画像はありませんでした（既に取得済み、または条件に一致しません）";
        } else {
            StringBuilder suffix = new StringBuilder();
            if (duplicates[1] > 0) {
                suffix.append("（類似 ").append(duplicates[1]).append(" 枚を大きい方へ入れ替え）");
            }
            if (duplicates[0] > 0) {
                suffix.append("（類似 ").append(duplicates[0]).append(" 枚をスキップ）");
            }
            message = "Danbooru: " + newCount + " 枚を追加しました" + suffix;
        }
        summary.set(message);
        context.message(message);
    }

    /** Waits for the scanner to finish the folder, stopping promptly when the task is cancelled. */
    private void awaitScan(Folder folder, TaskContext context) throws InterruptedException {
        if (folder == null) {
            return;
        }
        scanner.scanFolder(folder.id());
        long deadline = System.nanoTime() + Duration.ofMinutes(3).toNanos();
        while (scanner.state().scanning() && System.nanoTime() < deadline) {
            context.checkCancelled();
            Thread.sleep(50);
        }
    }

    /** Prefers the copy with more pixels, using the byte size to break a tie. */
    private static boolean isBetter(long pixels, long bytes, Photo existing) {
        long previousPixels = (long) existing.width() * existing.height();
        return pixels != previousPixels ? pixels > previousPixels : bytes > existing.byteSize();
    }

    private static CollectedImage findTwin(List<CollectedImage> kept, long hash) {
        for (CollectedImage image : kept) {
            if (image.hash() != 0 && ImageHashes.distance(hash, image.hash()) <= ImageHashes.DUPLICATE_DISTANCE) {
                return image;
            }
        }
        return null;
    }

    /** Shows the final toast, clears the active collection and starts the next queued one. */
    private void danbooruFinished(Task<?> task) {
        if (danbooruTask != task) {
            return;
        }
        if (task.state() == TaskState.FAILED) {
            Throwable error = task.error();
            new ARXToast(this).show(ARXToast.Severity.ERROR, "Danbooru",
                    "Danbooru の取得に失敗: " + (error == null ? task.detail() : error.getMessage()));
        } else if (task.state() == TaskState.CANCELLED) {
            new ARXToast(this).show(ARXToast.Severity.WARNING, "Danbooru", "キャンセルしました");
        } else {
            String message = danbooruSummary.get();
            if (!message.isBlank()) {
                new ARXToast(this).show(ARXToast.Severity.SUCCESS, "Danbooru", message);
            }
        }
        danbooruTask = null;
        DanbooruSettings.clearActive();
        DanbooruSettings.Queued next = DanbooruSettings.dequeue();
        if (next != null) {
            DanbooruImporter.Rating rating = DanbooruImporter.Rating.fromCode(next.ratingCode());
            startDanbooruJob(new DanbooruDialog.Request(next.tag(), rating, next.count(), false), danbooruTarget(next.tag()));
        }
    }

    private JComponent statusBar() {
        JPanel bar = new ARXPanel(new MigLayout("insets 6 14 6 14, gap 12, hideMode 3"));
        bar.setBackground(Theme.SIDEBAR);
        bar.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        JPanel left = new ARXFlexPanel().gap(0);
        left.add(statusMessage);
        bar.add(left);
        JPanel selection = new ARXPanel(new MigLayout("insets 0, gap 0, alignx center, hideMode 3"));
        selection.setOpaque(false);
        selectionFileName.putClientProperty("html.disable", Boolean.TRUE);
        selectionFileName.setVisible(false);
        selection.add(selectionFileName, "w 0:pref, shrinkprio 200");
        selection.add(selectionInfo);
        // Give the selection the remaining space without letting its text size the main pane.
        bar.add(selection, "w 0:0:, growx, pushx");
        JPanel right = new ARXFlexPanel().gap(10);
        progress.setPreferredSize(new Dimension(140, 10));
        progress.setVisible(false);
        progress.setBorderPainted(false);
        right.add(progress);
        right.add(statusCount);
        bar.add(right);
        return bar;
    }

    private JComponent welcome() {
        JPanel outer = new ARXPanel(new MigLayout("insets 0, fill, hideMode 3"));
        outer.setBackground(Theme.SIDEBAR);
        JPanel card = new ARXPanel(new MigLayout("insets 20, gap 0, flowy, alignx center, hideMode 3"));
        card.setOpaque(false);
        JLabel icon = new ARXLabel(Icons.image(72, Theme.ACCENT));
        icon.setAlignmentX(CENTER_ALIGNMENT);
        card.add(icon);
        card.add(Box.createVerticalStrut(26));
        JLabel title = new ARXLabel("写真をまとめて、すぐに見つける");
        title.setFont(Theme.font(Font.BOLD, 26));
        title.setForeground(Theme.TEXT);
        title.setAlignmentX(CENTER_ALIGNMENT);
        card.add(title);
        card.add(Box.createVerticalStrut(10));
        JLabel description = new ARXLabel("フォルダを登録すると、サムネイルとメタデータを自動で作成し、");
        description.setFont(Theme.font(Font.PLAIN, 13));
        description.setForeground(Theme.MUTED);
        description.setAlignmentX(CENTER_ALIGNMENT);
        card.add(description);
        JLabel description2 = new ARXLabel("その後の追加・変更・削除もバックグラウンドで追跡します。");
        description2.setFont(Theme.font(Font.PLAIN, 13));
        description2.setForeground(Theme.MUTED);
        description2.setAlignmentX(CENTER_ALIGNMENT);
        card.add(description2);
        card.add(Box.createVerticalStrut(26));
        ARXButton add = new ARXButton("フォルダを追加", Icons.folder(17, Theme.MUTED), ARXButton.Variant.SECONDARY, this::openScanFolders);
        add.setFont(Theme.font(Font.PLAIN, 13));
        add.setAlignmentX(CENTER_ALIGNMENT);
        card.add(add);
        card.add(Box.createVerticalStrut(22));
        welcomePath.setText("ライブラリ: " + shortenPath(library.location().toString(), 78));
        card.add(welcomePath);
        card.add(Box.createVerticalStrut(8));
        JLabel local = new ARXLabel("写真は移動・変更されません。メタデータはこのコンピューターの SQLite に保存されます。");
        local.setFont(Theme.font(Font.PLAIN, 10));
        local.setForeground(Theme.FAINT);
        local.setAlignmentX(CENTER_ALIGNMENT);
        card.add(local);
        outer.add(card, "align center");
        return outer;
    }

    /** The application menu shown by the main window and by every detached activity window. */
    private JMenu toyboxMenu() {
        JMenu menu = new ARXMenu("ToyBox");
        menu.add(PRESENTATION.menuItem(ActionId.RESTART, () -> performApplicationAction(ActionId.RESTART)));
        menu.add(PRESENTATION.menuItem(ActionId.QUIT, () -> performApplicationAction(ActionId.QUIT)));
        return menu;
    }

    private JMenuBar menuBar() {
        JMenuBar bar = new JMenuBar();
        bar.add(toyboxMenu());
        libraryMenu = buildLibraryMenu();
        bar.add(libraryMenu);
        consoleMenu = buildConsoleMenu();
        bar.add(consoleMenu);
        return bar;
    }

    /** The menu which belongs to an activity, or null when that activity has none of its own. */
    private JMenu activityMenu(String id) {
        return switch (id) {
        case "viewer" -> libraryMenu;
        case "console" -> consoleMenu;
        default -> null;
        };
    }

    /** Puts an activity menu back beside the application menu in its usual order. */
    private void restoreActivityMenu(JMenu menu) {
        JMenuBar bar = getJMenuBar();
        if (bar == null) {
            return;
        }
        if (menu == libraryMenu) {
            bar.add(menu, Math.min(1, bar.getMenuCount()));
        } else {
            bar.add(menu);
        }
    }

    /**
     * The library activity's commands. The menu moves into the detached window with that activity,
     * so dialogs opened from it are owned by the window currently showing the menu.
     */
    private JMenu buildLibraryMenu() {
        JMenu library = new ARXMenu("ライブラリ");
        library.add(PRESENTATION.menuItem(ActionId.OPEN_SCAN_FOLDERS,
                () -> performApplicationAction(ActionId.OPEN_SCAN_FOLDERS, menuWindow(library))));
        library.add(PRESENTATION.menuItem(ActionId.SCAN_ALL,
                () -> performApplicationAction(ActionId.SCAN_ALL, menuWindow(library))));
        library.addSeparator();
        library.add(PRESENTATION.menuItem(ActionId.SHOW_ALL_PHOTOS,
                () -> performApplicationAction(ActionId.SHOW_ALL_PHOTOS, menuWindow(library))));
        library.add(PRESENTATION.menuItem(ActionId.SHOW_FAVORITES,
                () -> performApplicationAction(ActionId.SHOW_FAVORITES, menuWindow(library))));
        library.add(PRESENTATION.menuItem(ActionId.SHOW_RECENT_PHOTOS,
                () -> performApplicationAction(ActionId.SHOW_RECENT_PHOTOS, menuWindow(library))));
        library.addSeparator();
        library.add(PRESENTATION.menuItem(ActionId.START_SLIDESHOW,
                () -> performApplicationAction(ActionId.START_SLIDESHOW, menuWindow(library))));
        library.add(PRESENTATION.menuItem(ActionId.FOCUS_SEARCH,
                () -> performApplicationAction(ActionId.FOCUS_SEARCH, menuWindow(library))));
        library.add(PRESENTATION.menuItem(ActionId.MANAGE_TAGS,
                () -> performApplicationAction(ActionId.MANAGE_TAGS, menuWindow(library))));
        library.addSeparator();
        inspectorItem.setText(I.translate(ActionId.SHOW_INSPECTOR.label()));
        PRESENTATION.registerAccelerator(inspectorItem, ActionId.SHOW_INSPECTOR);
        inspectorItem.addActionListener(event -> setInspectorVisible(inspectorItem.isSelected()));
        library.add(inspectorItem);
        return library;
    }

    /** The window currently hosting a menu, or the main window while it has no ancestor. */
    private JFrame menuWindow(JMenu menu) {
        return SwingUtilities.getWindowAncestor(menu) instanceof JFrame frame ? frame : this;
    }

    /** The console activity's commands, shown wherever that activity currently lives. */
    private JMenu buildConsoleMenu() {
        JMenu console = new ARXMenu("コンソール");
        ARXMenuItem open = new ARXMenuItem("新しいコンソール");
        open.addActionListener(event -> consolePanel.openConsole());
        ARXMenuItem folder = new ARXMenuItem("フォルダを選んで開く…");
        folder.addActionListener(event -> consolePanel.openConsoleInFolder());
        ARXMenuItem duplicate = new ARXMenuItem("コンソールを複製する");
        duplicate.addActionListener(event -> consolePanel.duplicateConsole());
        ARXMenuItem kill = new ARXMenuItem("実行中のプロセスを強制終了");
        kill.addActionListener(event -> consolePanel.killActiveProcesses());
        ARXMenuItem close = new ARXMenuItem("コンソールを閉じる");
        close.addActionListener(event -> consolePanel.closeConsole());
        console.add(open);
        console.add(folder);
        console.addSeparator();
        console.add(duplicate);
        console.add(kill);
        console.addSeparator();
        console.add(close);
        // Tabs come and go while the menu is idle, so the commands which need one are enabled
        // only while the menu is opening.
        console.addMenuListener(new MenuListener() {
            @Override
            public void menuSelected(MenuEvent event) {
                boolean active = consolePanel.hasActiveConsole();
                duplicate.setEnabled(active);
                kill.setEnabled(consolePanel.canKillActiveProcesses());
                close.setEnabled(active);
            }

            @Override
            public void menuDeselected(MenuEvent event) {
            }

            @Override
            public void menuCanceled(MenuEvent event) {
            }
        });
        return console;
    }

    private void installApplicationActions(JFrame window) {
        ActionBindings<ActionId> application = REGISTRY
                .on(window.getRootPane(), ActionSurface.APPLICATION, JComponent.WHEN_IN_FOCUSED_WINDOW, window::isShowing);
        for (ActionId action : ActionId.values()) {
            if (action.surface() != ActionSurface.APPLICATION) {
                continue;
            }
            Runnable handler = () -> performApplicationAction(action, window);
            if (window == this && action != ActionId.TOGGLE_INSPECTOR) {
                application.bindAlternates(action, handler);
            } else {
                application.bind(action, handler);
            }
        }
    }

    private boolean minimizeOnEscape(KeyEvent event) {
        if (event.getID() != KeyEvent.KEY_PRESSED || event.getKeyCode() != KeyEvent.VK_ESCAPE
                || event.getModifiersEx() != 0 || keyboard.getFocusedWindow() != this
                || MenuSelectionManager.defaultManager().getSelectedPath().length != 0
                || getRootPane().getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).get(ESCAPE) != null) {
            // An open menu or a lightweight dialog can own Escape while this window has focus.
            return false;
        }
        setExtendedState(getExtendedState() | ICONIFIED);
        return true;
    }

    @Override
    public void dispose() {
        keyboard.removeKeyEventDispatcher(minimizeShortcut);
        for (ActivityButton activity : activityButtons) {
            if (activity.detachedWindow != null) {
                activity.detachedWindow.dispose();
                activity.detachedWindow = null;
            }
        }
        super.dispose();
    }

    private void performApplicationAction(ActionId action) {
        performApplicationAction(action, this);
    }

    private void performApplicationAction(ActionId action, JFrame window) {
        switch (action) {
        case TOGGLE_INSPECTOR -> toggleUiInspector();
        case SHOW_INSPECTOR -> setInspectorVisible(!inspectorItem.isSelected());
        case TOGGLE_DARK_MODE -> setDarkMode(!Theme.isDark());
        case OPEN_SCAN_FOLDERS -> openScanFolders(window);
        case SCAN_ALL -> scanner.scanAll();
        case OPEN_SETTINGS -> switchPane("settings");
        case OPEN_TASKS -> switchPane("tasks");
        case OPEN_LAUNCHER -> {
            if (launcher != null) {
                launcher.toggle();
            }
        }
        case RESTART -> Toybox.restart();
        case QUIT -> shutdown();
        case SHOW_ALL_PHOTOS -> selectMode(Sidebar.Mode.ALL, -1);
        case SHOW_FAVORITES -> selectMode(Sidebar.Mode.FAVORITES, -1);
        case SHOW_RECENT_PHOTOS -> selectMode(Sidebar.Mode.RECENT, -1);
        case START_SLIDESHOW -> openSlideshow();
        case FOCUS_SEARCH -> {
            if (settingsPanel.isShowing() && activityWindow(settingsPanel) == window) {
                settingsPanel.focusSearch();
            } else {
                search.requestFocusInWindow();
                search.selectAll();
            }
        }
        case MANAGE_TAGS -> new TagManager(window, tasks, this::tagsChanged).setVisible(true);
        default -> throw new IllegalArgumentException("Not an application action: " + action);
        }
    }

    private void installLibraryActions() {
        REGISTRY.on(grid, ActionSurface.LIBRARY, JComponent.WHEN_FOCUSED, this::libraryShortcutsActive)
                .bind(ActionId.LIBRARY_FAVORITE, () -> {
                    List<Photo> selected = grid.selectedPhotos();
                    if (!selected.isEmpty()) {
                        setFavorites(selected, !selected.get(0).favorite());
                    }
                })
                .bind(ActionId.LIBRARY_REVEAL, () -> {
                    List<Photo> selected = grid.selectedPhotos();
                    if (!selected.isEmpty()) {
                        reveal(selected.get(0).origin());
                    }
                })
                .bind(ActionId.LIBRARY_COPY_PATH, () -> copyPaths(grid.selectedPhotos()))
                .bind(ActionId.LIBRARY_RELOAD, this::reloadSelectedPhotos);
    }

    private boolean libraryShortcutsActive() {
        return grid.isFocusOwner() && MenuSelectionManager.defaultManager().getSelectedPath().length == 0;
    }

    private void reloadSelectedPhotos() {
        reloadPhotos(grid.selectedPhotos());
    }

    private void reloadPhotos(List<Photo> photos) {
        if (photos.isEmpty()) {
            return;
        }
        cache.clear();
        tasks.execute(() -> {
            for (Photo target : photos) {
                scanner.reimport(target);
            }
        }, () -> statusMessage.setText(photos.size() + " 枚を再読み込みしています…"));
    }

    private void wireActions() {
        sidebar.setListener(new Sidebar.Listener() {
            @Override
            public void onSelect(Sidebar.Mode mode, long folderId) {
                selectMode(mode, folderId);
            }

            @Override
            public void onAddFolder() {
                performApplicationAction(ActionId.OPEN_SCAN_FOLDERS);
            }

            @Override
            public void onRescanFolder(long folderId) {
                scanner.scanFolder(folderId);
                statusMessage.setText("フォルダを再スキャンしています…");
            }

            @Override
            public void onSortFolder(long folderId, SortOrder order) {
                boolean applies = mode == Sidebar.Mode.FOLDER && MainWindow.this.folderId == folderId;
                tasks.setFolderSort(folderId, order, () -> {
                    if (applies) {
                        setViewSort(order);
                        refreshAll();
                    }
                });
            }

            @Override
            public void onRenameFolder(long folderId) {
                renameFolder(folderId);
            }

            @Override
            public void onRemoveFolder(long folderId) {
                removeFolder(folderId);
            }

            @Override
            public void onRemoveFolders(List<Long> folderIds) {
                removeFolders(folderIds);
            }

            @Override
            public void onDeleteFolderFromDisk(List<Long> folderIds) {
                deleteFolderFromDisk(folderIds);
            }

            @Override
            public void onRevealFolder(long folderId) {
                tasks.query(() -> library.folder(folderId), found -> {
                    if (found != null) {
                        found.ifPresent(folder -> reveal(folder.path()));
                    }
                });
            }

            @Override
            public void onEditFolderTags(long folderId) {
                java.awt.Point point = sidebar.getMousePosition();
                int x = point == null ? 24 : point.x;
                int y = point == null ? 24 : point.y;
                TagPicker.show(sidebar, x, y, tasks, folderId, MainWindow.this::tagsChanged);
            }

            @Override
            public void onManageTags() {
                performApplicationAction(ActionId.MANAGE_TAGS);
            }
        });
        grid.setOnSelection(photo -> {
            showInspector(photo);
            updateSelectionInfo();
        });
        grid.setOnStickyFolder(folderId -> {
            // Following the sticky header keeps the sidebar in sync while the grid is scrolled.
            // The preference is written by explicit selections and at exit, not here: this also
            // fires for every section a folder jump passes through on its way.
            sidebar.selectFolderSilently(folderId);
            mode = Sidebar.Mode.FOLDER;
            this.folderId = folderId;
        });
        grid.setOnTagFolder((folderId, point) -> tasks.query(() -> library.folder(folderId), found -> {
            if (found != null && found.isPresent()) {
                TagPicker.show(grid, point.x, point.y + 8, tasks, folderId, this::tagsChanged);
            }
        }));
        grid.setOnSortOrder(this::changeSortOrder);
        grid.setOnRemove(this::deletePhotos);
        grid.setOnDeleteFromDisk(this::deletePhotos);
        grid.setOnOpen(this::openViewer);
        grid.setOnContextMenu(this::showPhotoMenu);
        inspector.setListener(new PhotoInspector.Listener() {
            @Override
            public void onOpen(Photo photo) {
                openViewer(photo);
            }

            @Override
            public void onReveal(Photo photo) {
                reveal(photo.origin());
            }

            @Override
            public void onFavorite(Photo photo, boolean favorite) {
                setFavorite(photo, favorite);
            }

            @Override
            public void onRating(Photo photo, int rating) {
                tasks.setRating(photo.id(), rating, MainWindow.this::refreshAll);
            }

            @Override
            public void onCaption(Photo photo, String caption) {
                tasks.setCaption(photo.id(), caption, () -> {
                    inspectorPhoto = photo;
                    refreshAll();
                });
            }
        });
        zoom.addChangeListener(event -> savePreferences());
    }

    /**
     * Applies a sort order to one folder when the folder view is active, and to the whole view
     * otherwise. The folder header select is the only caller.
     *
     * @param targetFolder the folder to change, or -1 for the view-wide order
     * @param order the order to apply
     */
    private void changeSortOrder(long targetFolder, SortOrder order) {
        if (mode == Sidebar.Mode.FOLDER && targetFolder >= 0) {
            tasks.setFolderSort(targetFolder, order, () -> {
                if (mode == Sidebar.Mode.FOLDER && folderId == targetFolder) {
                    setViewSort(order);
                }
                refreshAll();
                savePreferences();
            });
        } else {
            WindowSettings.get().sortOrder.set(order.name());
            setViewSort(order);
            refreshAll();
            savePreferences();
        }
    }

    /** Toggles the details panel from the toolbar button, mirroring the menu item and shortcut. */
    private void toggleInspector() {
        setInspectorVisible(!inspectorItem.isSelected());
    }

    /** Shows or hides the details panel and remembers the choice. */
    private void setInspectorVisible(boolean visible) {
        inspectorItem.setSelected(visible);
        if (inspectorButton != null) {
            inspectorButton.setSelected(visible);
        }
        inspector.setVisible(visible);
        if (visible) {
            if (split.getRightComponent() != inspector) {
                split.setRightComponent(inspector);
            }
            split.setDividerSize(1);
            if (split.getWidth() > 0) {
                split.setDividerLocation(Math.max(0, split.getWidth() - 308));
            }
        } else {
            // Moving the divider to the edge is not enough: JSplitPane clamps it to the right
            // component's minimum width, which leaves the hidden inspector's space reserved.
            split.setRightComponent(null);
            split.setDividerSize(0);
        }
        split.revalidate();
        split.repaint();
        WindowSettings.get().inspectorVisible.set(visible);
    }

    /**
     * Starts the background services used by the main window.
     */
    public void start() {
        for (ActivityButton activity : activityButtons) {
            if (activity.detachedWindow != null && !activity.detachedWindow.isVisible()) {
                showDetachedActivity(activity);
            }
        }
        if (launcher == null && LauncherWindow.supported()) {
            launcher = new LauncherWindow(this::showLauncherPane, path -> {
                showLauncherPane("files");
                fileManager.openFavoriteTab(path);
            }, this::shutdown);
        }
        GitSyncService.start();
        // scanner.start() reads the folder catalog, so it has to run on the task thread; the
        // onDone callback is already delivered on the EDT by LibraryTasks.
        boolean scanOnStartup = WindowSettings.get().scanOnStartup.get();
        boolean sweep = WindowSettings.get().scanSweep.get();
        tasks.execute(() -> scanner.start(true, scanOnStartup, sweep), () -> {
            if (split != null && split.getWidth() > 0) {
                boolean visible = WindowSettings.get().inspectorVisible.get();
                if (visible != inspector.isVisible()) {
                    setInspectorVisible(visible);
                } else if (visible) {
                    // The divider can only be placed once the window has a width.
                    split.setDividerLocation(Math.max(0, split.getWidth() - 308));
                }
            }
        });
    }

    private void showLauncherPane(String pane) {
        switchPane(pane);
        if ("settings".equals(pane)) {
            settingsPanel.showLauncherSettings();
        }
    }

    /**
     * Adds folders, typically from the command line.
     *
     * @param folders the folders
     */
    public void addFolders(List<Path> folders) {
        for (Path folder : folders) {
            // scanner.addFolder() writes to the catalog, so keep it on the task thread and carry
            // the result (or the validation error) back to the EDT.
            Folder[] added = new Folder[1];
            String[] error = new String[1];
            tasks.execute(() -> {
                try {
                    added[0] = scanner.addFolder(folder);
                } catch (IllegalArgumentException e) {
                    error[0] = e.getMessage();
                }
            }, () -> {
                if (added[0] != null) {
                    selectMode(Sidebar.Mode.FOLDER, added[0].id());
                } else if (error[0] != null) {
                    statusMessage.setText(error[0]);
                }
            });
        }
        refreshAll();
    }

    /** Renames the sidebar label only; the directory on disk is never touched. */
    private void renameFolder(long id) {
        tasks.query(() -> library.folder(id), found -> {
            if (found == null || found.isEmpty()) {
                return;
            }
            String name = (String) JOptionPane
                    .showInputDialog(this, "フォルダの表示名", "名前を変更", JOptionPane.QUESTION_MESSAGE, null, null, found.get().name());
            if (name == null) {
                return;
            }
            String trimmed = name.trim();
            if (trimmed.isEmpty()) {
                statusMessage.setText("フォルダ名を入力してください");
                return;
            }
            tasks.renameFolder(id, trimmed, () -> {
                refreshAll();
                statusMessage.setText("フォルダ名を変更しました: " + trimmed);
            });
        });
    }

    private void openScanFolders() {
        openScanFolders(activityWindow(sidebarSplit));
    }

    private void openScanFolders(JFrame owner) {
        if (scanFoldersDialog == null || scanFoldersDialog.getOwner() != owner) {
            if (scanFoldersDialog != null) {
                scanFoldersDialog.dispose();
            }
            scanFoldersDialog = new ScanFoldersDialog(owner);
            scanFoldersDialog.setListener(new ScanFoldersDialog.Listener() {
                @Override
                public void onRegisterFolder(Path path) {
                    registerFolder(path);
                }

                @Override
                public void onClearFolders() {
                    int answer = JOptionPane
                            .showConfirmDialog(scanFoldersDialog, "登録されているすべてのフォルダと、ライブラリに記録された写真データを削除します。\n" + "ディスク上の写真ファイル自体は削除されません。", "監視フォルダをクリア", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
                    if (answer != JOptionPane.OK_OPTION) {
                        return;
                    }
                    // scanner.clearFolders() calls library.clearFolders() internally.
                    tasks.execute(scanner::clearFolders, () -> {
                        refreshScanFolders();
                        refreshAll();
                        statusMessage.setText("監視フォルダをクリアしました");
                    });
                }

                @Override
                public void onRemoveFolders(List<Long> folderIds) {
                    removeFolders(folderIds);
                }

                @Override
                public void onScanFolders(List<Long> folderIds) {
                    for (Long id : folderIds) {
                        scanner.scanFolder(id);
                    }
                    statusMessage.setText(folderIds.size() + " 件のフォルダをスキャンしています…");
                }

                @Override
                public void onScanEnabled(long folderId, boolean enabled) {
                    tasks.setFolderScanEnabled(folderId, enabled, () -> {
                        refreshScanFolders();
                        refreshAll();
                    });
                }

                @Override
                public void onStartupScanChanged(boolean enabled) {
                    WindowSettings.get().scanOnStartup.set(enabled);
                }

                @Override
                public void onSweepChanged(boolean enabled) {
                    WindowSettings.get().scanSweep.set(enabled);
                }
            });
        }
        refreshScanFolders();
        scanFoldersDialog.setVisible(true);
    }

    private void refreshScanFolders() {
        ScanFoldersDialog dialog = scanFoldersDialog;
        if (dialog == null) {
            return;
        }
        boolean scanOnStartup = WindowSettings.get().scanOnStartup.get();
        boolean sweep = WindowSettings.get().scanSweep.get();
        tasks.query(library::folders, folders -> {
            if (scanFoldersDialog == dialog && folders != null) {
                dialog.setFolders(folders, scanOnStartup, sweep);
            }
        });
    }

    private void registerFolder(Path path) {
        // scanner.addFolder() writes to the catalog; carry the result back to the EDT.
        Folder[] added = new Folder[1];
        String[] error = new String[1];
        tasks.execute(() -> {
            try {
                added[0] = scanner.addFolder(path);
            } catch (IllegalArgumentException e) {
                error[0] = e.getMessage();
            }
        }, () -> {
            if (added[0] == null) {
                if (error[0] != null) {
                    statusMessage.setText(error[0]);
                }
                return;
            }
            statusMessage.setText(path + " をスキャンしています…");
            refreshScanFolders();
            refreshAll();
        });
    }

    private void removeFolder(long folderId) {
        tasks.query(() -> library.folder(folderId), found -> {
            if (found == null || found.isEmpty()) {
                return;
            }
            int answer = JOptionPane.showConfirmDialog(this, "「" + found.get()
                    .name() + "」と配下のサブフォルダをライブラリから削除します。\n写真ファイル自体は削除されません。", "フォルダを削除", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (answer == JOptionPane.OK_OPTION) {
                // User-initiated removal deletes the whole tree in one transaction and unregisters
                // its watches.
                tasks.execute(() -> scanner.removeFolders(List.of(folderId)), () -> {
                    if (mode == Sidebar.Mode.FOLDER && this.folderId == folderId) {
                        mode = Sidebar.Mode.ALL;
                        this.folderId = -1;
                        scrollToSelectedFolder = false;
                        applySortForCurrentView();
                    }
                    refreshAll();
                });
            }
        });
    }

    /**
     * Removes one or more folders (and their subfolders) from the catalog, keeping files on disk.
     */
    private void removeFolders(List<Long> folderIds) {
        if (folderIds.isEmpty()) {
            return;
        }
        tasks.query(() -> folderIds.stream().map(id -> library.folder(id).map(Folder::name).orElse("ID " + id)).toList(), names -> {
            if (names == null || names.isEmpty()) {
                return;
            }
            String message = folderIds.size() == 1 ? "「" + names.get(0) + "」と配下のサブフォルダをライブラリから削除します。\n写真ファイル自体は削除されません。"
                    : "選択した " + folderIds.size() + " 件のフォルダと配下のサブフォルダをライブラリから削除します。\n写真ファイル自体は削除されません。";
            int answer = JOptionPane
                    .showConfirmDialog(this, message, "フォルダを削除", JOptionPane.OK_CANCEL_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (answer != JOptionPane.OK_OPTION) {
                return;
            }
            // One transaction for roots and their descendants; never deleteFolders(), which is only
            // for pruning auto-folders. The scanner batch also drops the watch registrations.
            tasks.execute(() -> scanner.removeFolders(folderIds), () -> {
                if (folderIds.contains(this.folderId)) {
                    mode = Sidebar.Mode.ALL;
                    this.folderId = -1;
                    scrollToSelectedFolder = false;
                    applySortForCurrentView();
                }
                refreshScanFolders();
                refreshAll();
            });
        });
    }

    /** Deletes the file or directory behind each selected folder, including everything below it. */
    private void deleteFolderFromDisk(List<Long> folderIds) {
        if (folderIds.isEmpty()) {
            return;
        }
        tasks.query(() -> {
            List<Folder> found = new ArrayList<>();
            for (long id : folderIds) {
                library.folder(id).ifPresent(found::add);
            }
            return found;
        }, folders -> {
            if (folders == null || folders.isEmpty()) {
                return;
            }
            String message;
            if (folders.size() == 1) {
                Folder folder = folders.getFirst();
                message = Files.isDirectory(folder.path()) ? "「" + folder.name() + "」とその中身をディスクから完全に削除します。元に戻せません。"
                        : "「" + folder.name() + "」をディスクから完全に削除します。元に戻せません。";
            } else {
                message = "選択した " + folders.size() + " 件のフォルダとその中身をディスクから完全に削除します。元に戻せません。";
            }
            int answer = JOptionPane
                    .showConfirmDialog(this, message, "ディスクから削除", JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE);
            if (answer != JOptionPane.OK_OPTION) {
                return;
            }
            tasks.execute(() -> {
                List<Long> removed = new ArrayList<>();
                for (Folder folder : folders) {
                    try {
                        if (Files.isDirectory(folder.path())) {
                            deleteTree(folder.path());
                        } else {
                            Files.deleteIfExists(folder.path());
                        }
                        removed.add(folder.id());
                    } catch (Exception ignored) {
                        // A locked or already missing path stays in the catalog for now.
                    }
                }
                scanner.removeFolders(removed);
            }, () -> {
                if (folderIds.contains(this.folderId)) {
                    mode = Sidebar.Mode.ALL;
                    this.folderId = -1;
                    scrollToSelectedFolder = false;
                    applySortForCurrentView();
                }
                refreshScanFolders();
                refreshAll();
            });
        });
    }

    /**
     * Removes a directory and everything inside it, files first so every directory ends up empty.
     */
    private void deleteTree(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path directory, IOException error) throws IOException {
                if (error != null) {
                    throw error;
                }
                Files.delete(directory);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private void selectMode(Sidebar.Mode mode, long folderId) {
        if (this.mode == mode && this.folderId == folderId) {
            // Clicking the entry which is already selected is not a no-op: the grid has been
            // scrolled elsewhere in the meantime, and the click means "take me back there".
            // Ignoring it made the sidebar look unresponsive on most repeats.
            revisit();
            return;
        }
        boolean folderToFolder = this.mode == Sidebar.Mode.FOLDER && mode == Sidebar.Mode.FOLDER && folderId >= 0;
        this.mode = mode;
        this.folderId = folderId;
        this.scrollToSelectedFolder = mode == Sidebar.Mode.FOLDER && folderId >= 0;
        if (mode != Sidebar.Mode.FOLDER) {
            grid.clearPinnedFolder();
        }
        rememberSelection();
        long targetFolder = folderId;
        applySortForCurrentView(() -> {
            if (folderToFolder && grid.scrollToFolder(targetFolder)) {
                // The grid already contains every folder section. Moving between them only needs a
                // scroll; reloading and re-sorting the whole library would land one step behind the
                // click.
                scrollToSelectedFolder = false;
            } else {
                refreshAll();
            }
        });
    }

    /**
     * Returns the grid to what the sidebar already has selected: the folder's section, or the first
     * photo for a whole-library view. A folder whose section is missing - nothing scanned yet - is
     * reloaded instead, and the jump then follows the data, as it does for a new selection.
     */
    private void revisit() {
        if (mode == Sidebar.Mode.FOLDER && folderId >= 0) {
            scrollToSelectedFolder = true;
            if (grid.scrollToFolder(folderId)) {
                scrollToSelectedFolder = false;
            } else {
                refreshAll();
            }
            return;
        }
        grid.scrollToTop();
    }

    /**
     * Remembers the sidebar selection - the view mode and, for a folder, its path - so the next
     * launch opens the same place even when the catalog is rebuilt with fresh identifiers.
     */
    private void rememberSelection() {
        Sidebar.Mode requestedMode = mode;
        long requestedFolder = folderId;
        WindowSettings.get().viewMode.set(requestedMode.name());
        if (requestedMode != Sidebar.Mode.FOLDER || requestedFolder < 0) {
            // The whole-library views win over an older folder: opening the previous folder after
            // quitting from "All photos" would not be what the window was showing.
            WindowSettings.get().selectedFolder.set("");
            return;
        }
        // The folder lookup is SQL, so it runs on the task thread and only the preference write
        // comes back to the EDT.
        tasks.query(() -> library.folder(requestedFolder), found -> WindowSettings.get().selectedFolder
                .set(found != null && found.isPresent() ? found.get().path().toString() : ""));
    }

    /** Restores the selection saved by the previous launch, when it still exists. */
    private void restoreViewSelection() {
        Sidebar.Mode saved = Sidebar.Mode.ALL;
        String modeName = WindowSettings.get().viewMode.get();
        if (modeName.isBlank()) {
            // A library saved before the mode existed always reopened the remembered folder.
            if (!WindowSettings.get().selectedFolder.get().isBlank()) {
                saved = Sidebar.Mode.FOLDER;
            }
        } else {
            try {
                saved = Sidebar.Mode.valueOf(modeName);
            } catch (IllegalArgumentException e) {
                saved = Sidebar.Mode.ALL;
            }
        }
        if (saved != Sidebar.Mode.FOLDER) {
            mode = saved;
            folderId = -1;
            refreshAll();
            return;
        }
        String path = WindowSettings.get().selectedFolder.get();
        if (path.isBlank()) {
            mode = Sidebar.Mode.ALL;
            folderId = -1;
            refreshAll();
            return;
        }
        // Catalog lookup happens on the task thread; the sidebar state changes back on the EDT.
        tasks.query(library::folders, folders -> {
            if (folders != null) {
                try {
                    String key = PathUtil.key(Path.of(path));
                    for (Folder folder : folders) {
                        if (PathUtil.key(folder.path()).equals(key)) {
                            mode = Sidebar.Mode.FOLDER;
                            folderId = folder.id();
                            scrollToSelectedFolder = true;
                            // The folder list already carries its sort, so there is no need for a
                            // second catalog round-trip before starting the first refresh.
                            setViewSort(folder.sort() == null ? SortOrder.NAME : folder.sort());
                            refreshAll();
                            return;
                        }
                    }
                } catch (RuntimeException e) {
                    // A stale or malformed preference is simply ignored.
                }
            }
            // The folder was removed from the library in the meantime: show the whole library.
            mode = Sidebar.Mode.ALL;
            folderId = -1;
            refreshAll();
        });
    }

    private void applySortForCurrentView() {
        applySortForCurrentView(null);
    }

    /** Reads the folder's sort off the EDT, then optionally continues on the EDT once it is set. */
    private void applySortForCurrentView(Runnable onApplied) {
        Sidebar.Mode requestedMode = mode;
        long requestedFolder = folderId;
        if (requestedMode != Sidebar.Mode.FOLDER) {
            setViewSort(preferredSort());
            if (onApplied != null) {
                onApplied.run();
            }
            return;
        }
        tasks.query(() -> library.folder(requestedFolder), found -> {
            // A newer selection may have arrived while the catalog was being read.
            if (requestedMode == mode && requestedFolder == folderId) {
                SortOrder order = found == null ? SortOrder.NAME : found.map(Folder::sort).orElse(SortOrder.NAME);
                setViewSort(order);
            }
            if (onApplied != null) {
                onApplied.run();
            }
        });
    }

    /** Records the order {@link #refreshAll()} should load the view with. */
    private void setViewSort(SortOrder order) {
        viewSort = order;
    }

    private SortOrder preferredSort() {
        try {
            return SortOrder.valueOf(WindowSettings.get().sortOrder.get());
        } catch (IllegalArgumentException e) {
            return SortOrder.NAME;
        }
    }

    private void showPhotoMenu(Photo photo, java.awt.Point point) {
        List<Photo> selected = grid.selectedPhotos();
        List<Photo> targets = selected.size() > 1 && selected.contains(photo) ? selected : List.of(photo);
        int count = targets.size();
        JPopupMenu menu = ARXContextMenu.of(m -> {
            m.menu(text(ActionId.LIBRARY_OPEN.label(), count), Icons.image())
                    .shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_OPEN))
                    .action(() -> openViewer(photo, targets));
            m.menu(text(photo.favorite() ? "Remove from favorites" : ActionId.LIBRARY_FAVORITE.label(), count), Icons
                    .star(14, Theme.GOLD, photo.favorite()))
                    .shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_FAVORITE))
                    .action(() -> setFavorites(targets, !photo.favorite()));
            m.separator();
            m.menu("Danbooruから収集", Icons.image()).action(() -> openDanbooru(suggestedTag(photo)));
            m.menu("AI編集…", Icons.pencil(14, Theme.MUTED))
                    .disableWhen(photo.isVideo())
                    .action(() -> showAiEditDialog(photo));
            // Either theme can take the picture; the terminal follows the preference at once.
            boolean background = canUseAsConsoleBackground(photo);
            m.menu(I.translate("Set as console background (light)"), Icons.sun())
                    .disableWhen(!background)
                    .action(() -> setConsoleBackground(photo, true));
            m.menu(I.translate("Set as console background (dark)"), Icons.moon())
                    .disableWhen(!background)
                    .action(() -> setConsoleBackground(photo, false));
            m.separator();
            m.menu(I.translate(ActionId.LIBRARY_REVEAL.label()), Icons.folder())
                    .shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_REVEAL))
                    .action(() -> reveal(photo.origin()));
            m.menu(text(ActionId.LIBRARY_COPY_PATH.label(), count), Icons.clipboard())
                    .shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_COPY_PATH))
                    .action(() -> copyPaths(targets));
            m.menu(text(ActionId.LIBRARY_RELOAD.label(), count), Icons.refresh())
                    .shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_RELOAD))
                    .action(() -> reloadPhotos(targets));
            m.separator();
            m.menu("このフォルダから重複画像を削除", Icons.trash(14, Theme.DANGER))
                    .disableWhen(photo.archived())
                    .action(() -> deleteFolderDuplicates(photo));
            m.separator();
            // One entry for both outcomes: the dialog's toggle decides whether the files stay.
            m.menu("写真を削除…", Icons.trash(14, Theme.DANGER))
                    .shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_REMOVE))
                    .action(() -> deletePhotos(targets));
        });
        menu.show(grid, point.x, point.y);
    }

    /**
     * Finds near-duplicates across every photo in the folder and offers to delete the smaller ones.
     */
    private void deleteFolderDuplicates(Photo photo) {
        long folderId = photo.folderId();
        tasks.query(() -> {
            library.ensurePhotoHashes();
            List<Photo> duplicates = new ArrayList<>();
            for (Long id : library.duplicateIdsInFolder(folderId, ImageHashes.DUPLICATE_DISTANCE)) {
                library.photo(id).ifPresent(duplicates::add);
            }
            return duplicates;
        }, duplicates -> {
            if (duplicates == null || duplicates.isEmpty()) {
                new ARXToast(this).show(ARXToast.Severity.INFO, "重複画像", "このフォルダに重複画像は見つかりませんでした。");
                return;
            }
            deletePhotos(duplicates);
        });
    }

    private static Variable<String> text(String caption, int count) {
        return count > 1 ? I.translate(caption + " ({0} photos)", count) : I.translate(caption);
    }

    /** True when the row is a still image the terminal background can load. */
    private static boolean canUseAsConsoleBackground(Photo photo) {
        if (photo == null || photo.isUnreadable() || !PathUtil.isImage(photo.path())) {
            return false;
        }
        // An archive entry is readable while the archive itself still exists.
        return Files.isRegularFile(photo.archived() ? Path.of(photo.archivePath()) : photo.path());
    }

    /** Stores the picture as the terminal background for the selected colour scheme. */
    private void setConsoleBackground(Photo photo, boolean light) {
        ConsoleSettings settings = ConsoleSettings.get();
        (light ? settings.backgroundImageLight : settings.backgroundImageDark).set(photo.path().toAbsolutePath().normalize().toString());
        statusMessage.setText(I.translate("Console background updated").get());
    }

    /**
     * Deletes the selected photos after the shared confirmation, which also chooses whether the
     * original files stay on disk.
     */
    private void deletePhotos(List<Photo> photos) {
        deletePhotos(photos, LibrarySettings.confirmDelete());
    }

    /**
     * Deletes without showing the confirmation, used by the viewer where Delete already is an
     * explicit request. The remembered mode still decides whether the files are removed too.
     */
    private void deletePhotosWithoutPrompt(List<Photo> photos) {
        deletePhotos(photos, false);
    }

    /**
     * Runs the deletion, optionally after the confirmation. When it is skipped the remembered mode
     * decides, so turning the dialog off does not change what a delete does.
     */
    private void deletePhotos(List<Photo> photos, boolean confirm) {
        if (photos.isEmpty() || confirm && photoDeleteConfirmation != null && photoDeleteConfirmation.isShowing()) {
            return;
        }
        Runnable fromLibrary = () -> {
            List<Long> ids = photos.stream().map(Photo::id).toList();
            tasks.deletePhotos(ids, () -> {
                inspectorPhoto = null;
                inspector.show(null);
                refreshAll();
                moveViewerPastDeletion(photos);
            });
        };
        // File deletion and the batch catalog delete both run on the task thread.
        Runnable fromDisk = () -> tasks.deleteFromDisk(photos, result -> {
            int deleted = result == null ? 0 : result.deleted();
            int failed = result == null ? photos.size() : result.failed();
            inspectorPhoto = null;
            inspector.show(null);
            refreshAll();
            moveViewerPastDeletion(photos);
            statusMessage.setText(failed == 0 ? deleted + " 枚をディスクから削除しました" : deleted + " 枚を削除し、" + failed + " 枚は削除できませんでした");
        });
        if (!confirm) {
            (PhotoDeleteDialog.effectiveMode(photos).deletesFromDisk() ? fromDisk : fromLibrary).run();
            return;
        }
        photoDeleteConfirmation = PhotoDeleteDialog.show(deletionOwner(photos), photos, (mode, neverAsk) -> {
            // The choice is kept only when the user actually deletes; cancelling leaves the setting
            // as it was, so an accidental tick cannot turn every future confirmation off.
            if (neverAsk) {
                LibrarySettings.get().confirmDelete.set(false);
            }
            (mode.deletesFromDisk() ? fromDisk : fromLibrary).run();
        });
    }

    /**
     * Hosts the confirmation over the viewer when it shows one of the deleted photos, so the prompt
     * is not hidden behind the full-screen window; otherwise it stays on the main window.
     */
    private Component deletionOwner(List<Photo> photos) {
        Photo shown = viewer == null || !viewer.isShowing() ? null : viewer.photo();
        return shown != null && photos.stream().anyMatch(photo -> photo.id() == shown.id()) ? viewer : this;
    }

    /**
     * After a deletion, removes every deleted photo the viewer has shown from its navigation path,
     * so going back cannot land on a file which no longer exists.
     */
    private void moveViewerPastDeletion(List<Photo> deleted) {
        if (viewer == null || !viewer.isShowing()) {
            return;
        }
        deleted.forEach(viewer::discard);
    }

    private void setFavorites(List<Photo> photos, boolean favorite) {
        List<Long> ids = photos.stream().map(Photo::id).toList();
        tasks.setFavorites(ids, favorite, () -> {
            Photo lead = photos.isEmpty() ? null : photos.get(0).withFavorite(favorite);
            inspectorPhoto = lead;
            inspector.show(lead);
            refreshAll();
        });
    }

    /** Opens the file manager's ordered media list, resolving items as the viewer reaches them. */
    private void openMediaFiles(List<Path> paths, int start) {
        List<Path> files = List.copyOf(paths);
        closeViewer();
        viewer = ViewerWindow.openFiles(activityWindow(fileManager), files.size(), start, index -> mediaForViewer(files.get(index)),
                index -> PathUtil.isImage(files.get(index)), viewerListener(), this::viewerPlaceholder);
        viewer.setIconImages(activityImages("viewer"));
    }

    /** Resolves the catalog entry, or prepares the original source for standalone viewing. */
    private Photo mediaForViewer(Path path) throws IOException {
        FileBrowser.ArchiveLocation archive = FileBrowser.archiveLocation(path);
        Path catalogPath = path;
        if (archive != null) {
            // The catalog represents entries in a top-level ZIP or 7z by synthetic paths.
            catalogPath = Archives.isArchive(archive.file()) && FileBrowser.archiveLocation(archive.file()) == null
                    ? Archives.entryPath(archive.file(), archive.entryPath(path))
                    : null;
        }
        Photo photo = catalogPath == null ? null : library.photo(catalogPath);
        if (photo != null) {
            return photo;
        }
        // The image decoder can read a mounted entry, while mpv needs a physical path.
        Path readable = archive != null && PathUtil.isVideo(path) ? FileOperations.materialize(path) : path;
        return Photo.uncatalogued(path, readable);
    }

    private void openViewer(Photo photo) {
        openViewer(photo, grid.photos());
    }

    private void openViewer(Photo photo, List<Photo> selection) {
        if (photo == null) {
            return;
        }
        List<Photo> photos = selection == null || selection.isEmpty() ? grid.photos() : selection;
        if (photos.isEmpty()) {
            photos = List.of(photo);
        }
        closeViewer();
        viewer = ViewerWindow.open(activityWindow(sidebarSplit), photos, photo, viewerListener(), this::viewerPlaceholder);
        viewer.setIconImages(activityImages("viewer"));
    }

    private void closeViewer() {
        if (viewer != null) {
            // Also close a viewer that is still waiting for its first frame.
            viewer.dispose();
        }
    }

    private ViewerListener viewerListener() {
        return new ViewerListener() {
            @Override
            public void onApplicationAction(ActionId action) {
                performApplicationAction(action);
            }

            @Override
            public void onFavorite(Photo updated, boolean favorite) {
                if (updated.catalogued()) {
                    tasks.setFavorites(List.of(updated.id()), favorite, MainWindow.this::refreshAll);
                }
            }

            @Override
            public void onDelete(Photo photo) {
                if (photo != null) {
                    // The viewer's Delete key is explicit enough; skip the confirmation.
                    deletePhotosWithoutPrompt(List.of(photo));
                }
            }

            @Override
            public void onAiEdit(Photo photo) {
                showAiEditDialog(photo);
            }

            @Override
            public void onClose(Photo lastViewed) {
                // Leave the grid focused on, and scrolled to, the photo that was on screen when the
                // viewer closed rather than the one it was opened with.
                if (lastViewed != null && lastViewed.catalogued()) {
                    grid.select(lastViewed);
                }
            }

            @Override
            public long playbackPosition(long photoId) {
                return photoId >= 0 ? tasks.library().playbackPosition(photoId) : 0;
            }

            @Override
            public void onPlaybackPosition(long photoId, long millis) {
                tasks.execute(() -> tasks.library().savePlaybackPosition(photoId, millis), () -> tasks
                        .query(() -> tasks.library().playbackPositions(), grid::setPlaybackPositions));
            }
        };
    }

    /** Opens the AI editor for the photo selected in the grid. */
    private void aiEditSelected() {
        Photo lead = grid.selectedPhoto();
        if (lead == null) {
            new ARXToast(this).show(ARXToast.Severity.INFO, "AI編集", "編集する写真を選択してください");
            return;
        }
        if (lead.isVideo()) {
            new ARXToast(this).show(ARXToast.Severity.INFO, "AI編集", "動画はAI編集できません");
            return;
        }
        showAiEditDialog(lead);
    }

    /**
     * Opens the AI editor for one photo. A finished edit is saved beside the original and the
     * folder is rescanned, so the copy shows up in the grid without a manual import.
     *
     * @param photo the photo to edit
     */
    private void showAiEditDialog(Photo photo) {
        if (photo == null) {
            return;
        }
        BufferedImage preview = photo.catalogued() ? cache.get(photo.id(), photo.modifiedAt()) : null;
        AiEditDialog.show(activityWindow(sidebarSplit), photo, preview, saved -> {
            scanner.scanFolder(photo.folderId());
            new ARXToast(this).show(ARXToast.Severity.SUCCESS, "AI編集", "編集した画像を保存しました: " + saved.getFileName());
        });
    }

    /**
     * Loads the placeholder image stored for an unreadable photo, so the viewer can show the same
     * picture as the grid instead of an error. Runs on the viewer's loader thread.
     *
     * @param photo a photo whose original could not be decoded
     * @return the decoded placeholder, or null when the catalog has none
     */
    private BufferedImage viewerPlaceholder(Photo photo) {
        if (!photo.catalogued()) {
            return null;
        }
        try {
            return tasks.library().thumbnail(photo.id()).map(thumbnail -> Imagify.read(thumbnail.data()).toBufferedImage()).orElse(null);
        } catch (RuntimeException | IOError | LinkageError e) {
            return null;
        }
    }

    private void openSlideshow() {
        List<Photo> photos = grid.photos();
        if (photos.isEmpty()) {
            statusMessage.setText("スライドショーにする写真がありません");
            return;
        }
        Photo start = grid.selectedPhoto() == null ? photos.get(0) : grid.selectedPhoto();
        openViewer(start);
        if (viewer != null) {
            viewer.startSlideshow();
        }
    }

    private void setFavorite(Photo photo, boolean favorite) {
        tasks.setFavorites(List.of(photo.id()), favorite, () -> {
            Photo updated = photo.withFavorite(favorite);
            inspectorPhoto = updated;
            inspector.show(updated);
            refreshAll();
        });
    }

    private void copyPaths(List<Photo> photos) {
        if (photos.isEmpty()) {
            return;
        }
        StringBuilder text = new StringBuilder();
        for (Photo photo : photos) {
            if (text.length() > 0) {
                text.append(System.lineSeparator());
            }
            text.append(photo.path());
        }
        try {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text.toString()), null);
            statusMessage.setText(photos.size() > 1 ? photos.size() + " 枚のパスをコピーしました" : "パスをコピーしました");
        } catch (Exception e) {
            statusMessage.setText("パスをコピーできませんでした: " + e.getMessage());
        }
    }

    private void reveal(Path path) {
        try {
            Path target = java.nio.file.Files.isDirectory(path) ? path : path.getParent();
            if (target != null) {
                Desktop.getDesktop().open(target.toFile());
            }
        } catch (Exception e) {
            statusMessage.setText("フォルダを開けません: " + e.getMessage());
        }
    }

    private void setDarkMode(boolean dark) {
        Theme.setDark(dark);
        applyThemeUi();
    }

    /** Refreshes the UI after the theme was changed elsewhere (e.g. the settings dialog). */
    private void applyThemeUi() {
        // The settings page keeps its own view of the active theme: badges, the visible picks and
        // the current theme row.
        if (settingsPanel != null) {
            settingsPanel.refreshTheme();
        }
        // Theme.applyLookAndFeel() already calls FlatLaf.updateUI() for every window; doing it
        // again here double-installs UIs on custom renderers (the folder tree lost its rows).
        grid.repaint();
        sidebar.repaint();
        inspector.repaint();
        if (fileManager != null) {
            fileManager.applyListSettings();
        }
        repaint();
    }

    /**
     * Switches between light and dark mode.
     */
    public void toggleDarkMode() {
        setDarkMode(!Theme.isDark());
    }

    /** Opens the toolbar popup for choosing which tags a photo's folder must carry. */
    private void showTagFilter() {
        tasks.query(library::tags, tags -> {
            if (tags != null) {
                showTagFilterPopup(tags);
            }
        });
    }

    private void showTagFilterPopup(List<tuatha.de.danaan.media.Tag> tags) {
        JPopupMenu popup = new ARXContextMenu();
        JPanel panel = new ARXPanel(new MigLayout("insets 12 12 10 12, gap 0, hideMode 3"));
        panel.setBackground(Theme.SURFACE);
        panel.setPreferredSize(new Dimension(300, 360));
        ARXSearchField filter = new ARXSearchField("タグを検索", Icons.search());
        panel.add(filter, "dock north, growx, gapbottom 10");
        JPanel list = new ARXPanel(new MigLayout("insets 0, gap 0, flowy, fillx, hideMode 3"));
        list.setOpaque(false);
        List<JPanel> rows = new ArrayList<>();
        List<tuatha.de.danaan.media.Tag> rowTags = new ArrayList<>();
        for (tuatha.de.danaan.media.Tag tag : tags) {
            JCheckBox box = new ARXCheckBox(tag.name(), selectedTagIds.contains(tag.id()));
            box.setOpaque(false);
            box.setFont(Theme.font(Font.PLAIN, 13));
            box.setForeground(Theme.TEXT);
            box.addActionListener(event -> {
                if (box.isSelected()) {
                    selectedTagIds.add(tag.id());
                } else {
                    selectedTagIds.remove(tag.id());
                }
                updateTagFilterButton();
                refreshAll();
            });
            JPanel row = new ARXFlexPanel().gap(8);
            row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
            row.add(box, "growx, pushx");
            JLabel count = new ARXLabel(tag.folderCount() + " フォルダ");
            count.setFont(Theme.font(Font.PLAIN, 11));
            count.setForeground(Theme.MUTED);
            row.add(count);
            rows.add(row);
            rowTags.add(tag);
            list.add(row, "growx");
        }
        if (tags.isEmpty()) {
            JLabel empty = new ARXLabel("タグはまだありません");
            empty.setFont(Theme.font(Font.PLAIN, 12));
            empty.setForeground(Theme.MUTED);
            empty.setBorder(BorderFactory.createEmptyBorder(12, 4, 12, 4));
            list.add(empty);
        }
        Runnable applyFilter = () -> {
            String query = filter.getText() == null ? "" : filter.getText().trim().toLowerCase(java.util.Locale.ROOT);
            for (int i = 0; i < rows.size(); i++) {
                rows.get(i).setVisible(rowTags.get(i).name().toLowerCase(java.util.Locale.ROOT).contains(query));
            }
            list.revalidate();
            list.repaint();
        };
        filter.onTextChanged(applyFilter);
        JScrollPane scroll = new ARXScrollPane(list);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        panel.add(scroll, "grow, push");
        ARXButton clear = new ARXButton("選択を解除", null, ARXButton.Variant.DANGER, () -> {
            selectedTagIds.clear();
            updateTagFilterButton();
            refreshAll();
            popup.setVisible(false);
        });
        clear.setFont(Theme.font(Font.PLAIN, 12));
        clear.setEnabled(!selectedTagIds.isEmpty());
        ARXFlexPanel footer = new ARXFlexPanel().gap(0);
        footer.spacer();
        footer.add(clear);
        panel.add(footer, "dock south, growx, gaptop 10");
        popup.add(panel);
        popup.show(tagFilterButton, 0, tagFilterButton.getHeight());
        SwingUtilities.invokeLater(filter::requestFocusInWindow);
    }

    private void updateTagFilterButton() {
        tagFilterButton.setText(selectedTagIds.isEmpty() ? "タグ" : "タグ (" + selectedTagIds.size() + ")");
    }

    /** Toggles the video-only restriction without changing the sidebar mode or the search text. */
    private void toggleVideosOnly() {
        videosOnly = !videosOnly;
        WindowSettings.get().videosOnly.set(videosOnly);
        updateVideoFilterButton();
        scheduleRefresh();
    }

    private void updateVideoFilterButton() {
        if (videoFilterButton != null) {
            videoFilterButton.setSelected(videosOnly);
        }
    }

    /** Called after tags or folder assignments changed in one of the tag dialogs. */
    private void tagsChanged() {
        tasks.query(library::tags, tags -> {
            List<Long> existing = tags == null ? List.of() : tags.stream().map(tuatha.de.danaan.media.Tag::id).toList();
            selectedTagIds.removeIf(id -> !existing.contains(id));
            updateTagFilterButton();
            cache.retryMissing();
            refreshAll();
        });
    }

    private void scheduleRefresh() {
        if (!refreshScheduled) {
            refreshScheduled = true;
        }
        refreshTimer.restart();
    }

    /**
     * Starts a refresh. Called on the event dispatch thread, so every piece of UI state is captured
     * here; the catalog is then read and sorted on the refresh thread and only the result comes
     * back
     * to the event dispatch thread.
     */
    private void refreshAll() {
        long generation = ++refreshGeneration;
        grid.setLoading(true);
        Sidebar.Mode requestedMode = mode;
        long requestedFolder = folderId;
        SortOrder order = viewSort;
        String searchText = search.getText();
        List<Long> tagIds = List.copyOf(selectedTagIds);
        refresher.execute(() -> {
            try {
                RefreshData data = loadView(requestedMode, requestedFolder, order, searchText, tagIds);
                SwingUtilities.invokeLater(() -> {
                    if (generation == refreshGeneration) {
                        grid.setLoading(false);
                        applyRefresh(data);
                    }
                });
            } catch (RuntimeException e) {
                SwingUtilities.invokeLater(() -> {
                    if (generation == refreshGeneration) {
                        grid.setLoading(false);
                        statusMessage.setText("ライブラリを読み込めません: " + e.getMessage());
                    }
                });
            }
        });
    }

    /** Reads and sorts everything the current view needs. Never touches a Swing component. */
    private RefreshData loadView(Sidebar.Mode requestedMode, long requestedFolder, SortOrder order, String searchText, List<Long> tagIds) {
        List<Folder> folders = library.folders();
        LibraryStats stats = library.stats();
        PhotoFilter filter = switch (requestedMode) {
        case ALL, FOLDER -> PhotoFilter.all();
        case FAVORITES -> PhotoFilter.favorites();
        case RECENT -> PhotoFilter.recent();
        };
        filter = filter.withSort(order).withSearch(searchText).withTags(tagIds).withVideosOnly(videosOnly);
        List<Photo> photos = library.photos(filter);
        List<Folder> visibleFolders = folders.stream().filter(folder -> folder.photoCount() > 0).toList();
        if (filter.search() != null || !filter.tagIds().isEmpty() || filter.videosOnly()) {
            java.util.Set<Long> matched = new java.util.HashSet<>();
            for (Photo photo : photos) {
                matched.add(photo.folderId());
            }
            visibleFolders = folders.stream().filter(folder -> matched.contains(folder.id())).toList();
        }
        // A folder whose photos were removed falls back to the whole library. The view's sort is
        // reapplied on the event dispatch thread, which triggers another refresh with that order.
        boolean fallback = requestedMode == Sidebar.Mode.FOLDER && visibleFolders.stream()
                .noneMatch(folder -> folder.id() == requestedFolder);
        Sidebar.Mode effectiveMode = fallback ? Sidebar.Mode.ALL : requestedMode;
        long effectiveFolder = fallback ? -1 : requestedFolder;
        PhotoGrid.GroupMode grouping;
        List<Folder> sections = List.of();
        if (effectiveMode == Sidebar.Mode.ALL || effectiveMode == Sidebar.Mode.FOLDER) {
            sections = visibleFolders;
            photos = orderByFolder(photos, sections, effectiveMode == Sidebar.Mode.FOLDER);
            grouping = PhotoGrid.GroupMode.FOLDER;
        } else {
            grouping = filter.groupsByDate() ? PhotoGrid.GroupMode.DATE : PhotoGrid.GroupMode.NONE;
        }
        // Decode the screen which will actually be visible before the grid is installed on the EDT.
        // At startup that is the restored folder, which may be far below the first row.
        int warmFrom = 0;
        if (effectiveMode == Sidebar.Mode.FOLDER && effectiveFolder >= 0) {
            for (int i = 0; i < photos.size(); i++) {
                if (photos.get(i).folderId() == effectiveFolder) {
                    warmFrom = i;
                    break;
                }
            }
        }
        cache.warm(photos, warmFrom, THUMBNAIL_WARMUP);
        Map<Long, Long> positions = tasks.library().playbackPositions();
        return new RefreshData(stats, photos, visibleFolders, effectiveMode, effectiveFolder, grouping, sections, order, fallback, !folders
                .isEmpty(), positions);
    }

    /** Installs a loaded view on the event dispatch thread. Never touches the catalog. */
    private void applyRefresh(RefreshData data) {
        if (data.fallback()) {
            mode = Sidebar.Mode.ALL;
            folderId = -1;
            scrollToSelectedFolder = false;
            applySortForCurrentView();
            refreshAll();
            return;
        }
        if (scrollToSelectedFolder) {
            // The folder which triggered this load wins over a sticky header reported while the
            // previous rows were still on screen; otherwise a background paint would overwrite the
            // selection before the scroll below runs.
            mode = data.mode();
            folderId = data.folderId();
            if (mode == Sidebar.Mode.FOLDER && folderId >= 0) {
                grid.pinFolder(folderId);
            }
        } else if (data.mode() != Sidebar.Mode.FOLDER) {
            grid.clearPinnedFolder();
        }
        grid.setHasFolders(data.hasFolders());
        grid.setPhotos(data.photos(), data.grouping(), data.sections(), data.order(), data.mode() == Sidebar.Mode.FOLDER);
        grid.setPlaybackPositions(data.playbackPositions());
        // Only folders with a matching photo are shown while searching.
        sidebar.setData(data.stats(), data.visibleFolders(), data.mode(), data.folderId());
        statusCount.setText(data.stats().photos() + " 枚  ·  " + Photo.formatSize(data.stats().bytes()));
        updateSelectionInfo();
        updateWindowTitle();
        showInspector(grid.selectedPhoto());
        if (data.stats().folders() == 0 && data.mode() == Sidebar.Mode.ALL) {
            centerCards.show(center, "welcome");
        } else {
            centerCards.show(center, "grid");
        }
        if (scrollToSelectedFolder && data.mode() == Sidebar.Mode.FOLDER) {
            scrollToSelectedFolder = false;
            // Scroll before the first paint of this view: deferring it made the user see the top of
            // the library for one frame before the jump to the restored folder.
            grid.scrollToFolder(data.folderId());
        }
    }

    private List<Photo> orderByFolder(List<Photo> photos, List<Folder> folders, boolean perFolderSort) {
        if (photos.isEmpty()) {
            return photos;
        }
        Map<Long, List<Photo>> grouped = new HashMap<>();
        for (Photo photo : photos) {
            grouped.computeIfAbsent(photo.folderId(), id -> new ArrayList<>()).add(photo);
        }
        List<Photo> ordered = new ArrayList<>(photos.size());
        for (Folder folder : folders) {
            List<Photo> list = grouped.remove(folder.id());
            if (list != null) {
                if (perFolderSort) {
                    list.sort(comparator(folder.sort()));
                }
                ordered.addAll(list);
            }
        }
        for (List<Photo> list : grouped.values()) {
            ordered.addAll(list);
        }
        return ordered;
    }

    private Comparator<Photo> comparator(SortOrder order) {
        Comparator<Photo> name = Comparator.comparing(Photo::fileName, String.CASE_INSENSITIVE_ORDER);
        return switch (order) {
        case NAME -> name.thenComparing(Comparator.comparingLong(Photo::capturedAt).reversed());
        case DATE_OLDEST -> Comparator.comparingLong(Photo::capturedAt).thenComparing(name);
        case SIZE -> Comparator.comparingLong(Photo::byteSize).reversed().thenComparing(name);
        default -> Comparator.comparingLong(Photo::capturedAt).reversed().thenComparing(name);
        };
    }

    /** Shows the selected file's details, or the aggregate of a multi-selection. */
    private void updateSelectionInfo() {
        List<Photo> selected = grid.selectedPhotos();
        String fileName = selected.size() == 1 ? selected.get(0).fileName() : null;
        selectionFileName.setText(fileName);
        selectionFileName.setToolTipText(fileName);
        selectionFileName.setVisible(fileName != null);
        if (selected.isEmpty()) {
            selectionInfo.setText("");
            return;
        }
        if (selected.size() == 1) {
            Photo photo = selected.get(0);
            String duration = photo.durationLabel().isEmpty() ? "" : photo.durationLabel() + "  ·  ";
            selectionInfo.setText((fileName == null ? "" : "  ·  ") + duration + photo.dimensionsLabel() + "  ·  " + photo
                    .capturedLabel() + "  ·  " + Photo.formatSize(photo.byteSize()));
        } else {
            long bytes = 0;
            for (Photo photo : selected) {
                bytes += photo.byteSize();
            }
            selectionInfo.setText(selected.size() + " 枚  ·  合計 " + Photo.formatSize(bytes));
        }
    }

    private void showInspector(Photo photo) {
        if (photo == null) {
            if (inspectorPhoto != null) {
                inspectorPhoto = null;
                inspector.show(null);
            }
            return;
        }
        if (inspectorPhoto != null && inspectorPhoto.id() == photo.id() && inspectorPhoto.equals(photo)) {
            return;
        }
        inspectorPhoto = photo;
        inspector.show(photo);
    }

    private void applyState(LibraryScanner.State state) {
        progress.setVisible(state.scanning());
        if (state.scanning()) {
            if (state.total() > 0) {
                progress.setIndeterminate(false);
                progress.setMaximum(Math.max(1, state.total()));
                progress.setValue(Math.min(state.total(), state.processed()));
            } else {
                progress.setIndeterminate(true);
            }
            String detail = state.message() == null || state.message().isBlank() ? "スキャン中" : state.message();
            if (state.total() > 0) {
                detail += "  (" + state.processed() + " / " + state.total() + ")";
            }
            detail += "  ·  " + formatDuration(state.elapsed());
            statusMessage.setText(shorten(detail, 110));
        } else {
            progress.setIndeterminate(false);
            progress.setVisible(false);
            if (state.errors() > 0) {
                statusMessage.setText(state.message() == null || state.message().isBlank() ? state.errors() + " 件のファイルはプレースホルダーとして取り込みました"
                        : shorten(state.message(), 110));
            } else if (state.imported() > 0) {
                statusMessage.setText(state.imported() + " 枚の写真を更新しました  (" + formatDuration(state.elapsed()) + ")");
            } else if (!state.elapsed().isZero()) {
                statusMessage.setText("スキャン完了  (" + formatDuration(state.elapsed()) + ")");
            } else {
                statusMessage.setText("準備完了");
            }
        }
    }

    /** Renders a scan duration in a form that stays readable from milliseconds to hours. */
    private static String formatDuration(java.time.Duration duration) {
        long millis = duration.toMillis();
        if (millis < 1000) {
            return millis + "ms";
        }
        long seconds = millis / 1000;
        if (seconds < 60) {
            return (millis / 100) / 10 + "." + (millis / 100) % 10 + "秒";
        }
        long minutes = seconds / 60;
        long rest = seconds % 60;
        if (minutes < 60) {
            return minutes + "分" + rest + "秒";
        }
        return minutes / 60 + "時間" + minutes % 60 + "分";
    }

    private static String shorten(String text, int max) {
        return text == null || text.length() <= max ? text : text.substring(0, Math.max(0, max - 1)) + "…";
    }

    private static String shortenPath(String text, int max) {
        if (text.length() <= max) {
            return text;
        }
        int side = Math.max(8, (max - 1) / 2);
        return text.substring(0, side) + "…" + text.substring(text.length() - side);
    }

    private void restorePreferences() {
        WindowSettings settings = WindowSettings.get();
        int savedWidth = settings.windowWidth.get();
        int savedHeight = settings.windowHeight.get();
        int x = settings.windowX.get();
        int y = settings.windowY.get();
        // The saved position may live on any display, not just the primary one: pick the screen
        // that holds most of the former window instead of comparing against the primary's bounds.
        GraphicsDevice device = x == Integer.MIN_VALUE || y == Integer.MIN_VALUE ? null
                : screenShowing(new Rectangle(x, y, savedWidth, savedHeight));
        Rectangle screen = usableBounds(device);
        int width = Math.min(savedWidth, Math.max(980, screen.width - 40));
        int height = Math.min(savedHeight, Math.max(640, screen.height - 60));
        if (device == null) {
            setSize(width, height);
            setLocationRelativeTo(null);
        } else {
            setBounds(new Rectangle(x, y, width, height));
        }
        if (settings.windowMaximized.get()) {
            setExtendedState(MAXIMIZED_BOTH);
        }
        zoom.setValue(settings.thumbSize.get());
        grid.setThumbSize(zoom.getValue());
        viewSort = preferredSort();
    }

    /** Screen holding most of the given rectangle, or {@code null} when it is off every display. */
    private static GraphicsDevice screenShowing(Rectangle bounds) {
        GraphicsDevice best = null;
        int bestArea = 0;
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            Rectangle overlap = device.getDefaultConfiguration().getBounds().intersection(bounds);
            int area = overlap.width * overlap.height;
            if (area > bestArea) {
                bestArea = area;
                best = device;
            }
        }
        return best;
    }

    /**
     * Usable area of a screen, excluding task bars and docks. A {@code null} device means the
     * primary display.
     */
    private static Rectangle usableBounds(GraphicsDevice device) {
        if (device == null) {
            device = GraphicsEnvironment.getLocalGraphicsEnvironment().getDefaultScreenDevice();
        }
        Rectangle bounds = device.getDefaultConfiguration().getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(device.getDefaultConfiguration());
        bounds.x += insets.left;
        bounds.y += insets.top;
        bounds.width -= insets.left + insets.right;
        bounds.height -= insets.top + insets.bottom;
        return bounds;
    }

    private void savePreferences() {
        // A folder jump animates through the sections between the old and the new selection. When
        // the window closes mid-glide the sticky header still names a folder on the way, so persist
        // the animation's destination instead: that is the folder the user picked.
        if (mode == Sidebar.Mode.FOLDER) {
            // A pinned selection survives the glide, even when the folder is too close to the end
            // of the library to reach the top of the viewport.
            long target = grid.scrollTargetFolder();
            if (target < 0) {
                target = grid.visibleFolderId();
            }
            if (target >= 0) {
                folderId = target;
            }
        }
        // Save the sidebar selection at exit: the folder the window was showing, or the library
        // view, so the next launch resumes exactly there.
        rememberSelection();
        WindowSettings settings = WindowSettings.get();
        settings.thumbSize.set(zoom.getValue());
        if (mode != Sidebar.Mode.FOLDER) {
            settings.sortOrder.set(viewSort.name());
        }
        boolean maximized = (getExtendedState() & MAXIMIZED_BOTH) != 0;
        settings.windowMaximized.set(maximized);
        if (!maximized) {
            settings.windowX.set(getX());
            settings.windowY.set(getY());
            settings.windowWidth.set(getWidth());
            settings.windowHeight.set(getHeight());
        } else {
            // A maximized frame spans its whole screen, so remember the display's origin instead:
            // the next launch uses it to reopen on the same screen before maximizing again.
            GraphicsConfiguration configuration = getGraphicsConfiguration();
            if (configuration != null) {
                Rectangle display = configuration.getBounds();
                settings.windowX.set(display.x);
                settings.windowY.set(display.y);
            }
        }
    }

    /** Called when a newer instance takes over; shuts down on the event dispatch thread. */
    public void requestShutdown() {
        SwingUtilities.invokeLater(this::shutdown);
    }

    /** Logs every thread when the event dispatch thread stops responding, for hang diagnosis. */
    private void watchUiResponsiveness() {
        boolean dumped = false;
        while (uiWatchdogRunning) {
            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
            long stalled = System.nanoTime() - uiHeartbeat;
            if (stalled > TimeUnit.SECONDS.toNanos(3)) {
                if (!dumped) {
                    dumped = true;
                    System.err.println("=== ToyBox UI stalled for " + TimeUnit.NANOSECONDS.toMillis(stalled) + " ms ===");
                    Thread.getAllStackTraces().forEach((thread, stack) -> {
                        System.err.println("\"" + thread.getName() + "\" " + thread.getState());
                        for (StackTraceElement frame : stack) {
                            System.err.println("    at " + frame);
                        }
                    });
                    System.err.println("=== end of thread dump ===");
                }
            } else {
                dumped = false;
            }
        }
    }

    private void shutdown() {
        if (shuttingDown) {
            return;
        }
        shuttingDown = true;
        uiWatchdogRunning = false;
        heartbeat.stop();
        refreshTimer.stop();
        if (launcher != null) {
            launcher.close();
        }
        GitSyncService.stop();
        if (consolePanel != null) {
            consolePanel.flushState();
        }
        savePreferences();
        Preferences.storeAll();
        refresher.shutdownNow();
        if (viewer != null) {
            viewer.dispose();
        }
        List<CompletableFuture<Void>> terminalTerminations = new ArrayList<>();
        if (consolePanel != null) {
            terminalTerminations.addAll(consolePanel.closeAll());
        }
        // Close the UI on the event dispatch thread first: a scanner thread stuck in filesystem
        // I/O must never keep the window on screen.
        dispose();
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(5000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            // halt() bypasses shutdown hooks; a blocked hook must not keep the process alive.
            Runtime.getRuntime().halt(0);
        }, "danaan-exit-watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
        Thread cleanup = new Thread(() -> {
            long terminalDeadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
            for (java.util.concurrent.CompletableFuture<Void> termination : terminalTerminations) {
                long remaining = terminalDeadline - System.nanoTime();
                if (remaining <= 0) break;
                try {
                    termination.get(remaining, TimeUnit.NANOSECONDS);
                } catch (Exception ignored) {
                }
            }
            try {
                tasks.close();
            } catch (RuntimeException ignored) {
            }
            try {
                scanner.close();
            } catch (RuntimeException ignored) {
            }
            try {
                cache.close();
            } catch (RuntimeException ignored) {
            }
            try {
                library.close();
            } catch (RuntimeException ignored) {
            }
            System.exit(0);
        }, "danaan-cleanup");
        cleanup.setDaemon(false);
        cleanup.start();
    }
}
