/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file.ui;

import static java.nio.file.StandardWatchEventKinds.*;
import static tuatha.de.danaan.action.DanaanActions.*;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.KeyboardFocusManager;
import java.awt.LayoutManager;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.datatransfer.StringSelection;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.HierarchyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

import javax.swing.Box;
import javax.swing.DefaultListModel;
import javax.swing.DropMode;
import javax.swing.Icon;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JMenu;
import javax.swing.MenuSelectionManager;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JSplitPane;
import javax.swing.JTable;
import javax.swing.JViewport;
import javax.swing.KeyStroke;
import javax.swing.RowFilter;
import javax.swing.ListCellRenderer;
import javax.swing.ListModel;
import javax.swing.ListSelectionModel;
import javax.swing.RowSorter.SortKey;
import javax.swing.Scrollable;
import javax.swing.SortOrder;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.TransferHandler;
import javax.swing.filechooser.FileSystemView;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.TableColumn;
import javax.swing.table.TableModel;
import javax.swing.table.TableRowSorter;
import javax.swing.text.JTextComponent;

import com.formdev.flatlaf.util.SystemFileChooser.FileNameExtensionFilter;
import com.formdev.flatlaf.util.UIScale;

import laevatain.component.ARXToast;
import kiss.I;
import laevatain.action.ActionBindings;
import laevatain.api.ComponentHelper;
import laevatain.component.ARXButton;
import laevatain.component.ARXComboBox;
import laevatain.component.ARXSearchField;
import laevatain.component.ARXContextMenu;
import laevatain.component.ARXDialog;
import laevatain.component.ARXFileChooser;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXPanel;
import laevatain.component.ARXList;
import laevatain.component.ARXScrollPane;
import laevatain.component.ARXSplitPane;
import laevatain.component.ARXTable;
import laevatain.component.ARXWrapLabel;
import laevatain.composite.ARXNavList;
import laevatain.composite.ARXSectionListPanel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.task.Task;
import laevatain.task.TaskState;
import laevatain.task.VirtualThreadPool;
import laevatain.util.Ime;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.action.ActionId;
import tuatha.de.danaan.action.ActionSurface;
import tuatha.de.danaan.file.FileBrowser;
import psychopath.Transfer;
import tuatha.de.danaan.file.ClipboardImage;
import tuatha.de.danaan.file.FileClipboard;
import tuatha.de.danaan.file.FileLocation;
import tuatha.de.danaan.file.FileOperations;
import tuatha.de.danaan.file.FileRename;
import tuatha.de.danaan.file.FileTransfer;
import tuatha.de.danaan.file.FileTab;
import tuatha.de.danaan.file.FileTabs;
import tuatha.de.danaan.file.WindowsDisplayMode;
import tuatha.de.danaan.setting.FavoriteFolders;
import tuatha.de.danaan.setting.FileListSettings;
import tuatha.de.danaan.setting.FileSettings;
import tuatha.de.danaan.setting.WindowSettings;
import tuatha.de.danaan.util.FileIcons;
import tuatha.de.danaan.util.PathUtil;
import tuatha.de.danaan.util.SizeFormat;
import tuatha.de.danaan.util.Translations;

/** A file manager with pinned folder tabs and a detailed file list, without a directory tree. */
public final class FileManagerPanel extends JPanel implements ComponentHelper<FileManagerPanel> {
    public interface Listener {
        /** Opens the media list in display order, starting at the requested item. */
        void openMedia(List<Path> paths, int start);

        /** Called when the visible file manager's divider moves. */
        default void dividerMoved(int location) {
        }

        /** Opens a terminal in a real filesystem directory. */
        default void openTerminal(Path directory) {
        }

        /** Applies a rename from the file operation thread. */
        default void renameFiles(List<FileRename.Change> changes) throws IOException {
            FileRename.apply(changes);
        }
    }

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm");

    private static final String DATE_WIDTH_SAMPLE = DATE.format(LocalDateTime.of(2000, 1, 1, 0, 0));

    /** Home cards are fixed size; the wrap panel only decides how many fit per row. */
    private static final int CARD_WIDTH = 220;

    private static final int CARD_HEIGHT = 42;

    private static final int CARD_GAP_X = 6;

    private static final int CARD_GAP_Y = 4;

    /** Horizontal insets of the single MigLayout column in {@link HomeContent}. */
    private static final int HOME_INSET_X = 18 + 18;

    private final Listener listener;

    private final FileTabs tabs;

    private final FileBrowser browser = new FileBrowser();

    private final FileOperations operations = new FileOperations();

    /** The pinned folders use the same navigation list as the library sidebar and settings. */
    private final ARXNavList tabList = new ARXNavList();

    private final List<FileBrowser.Entry> entries = new ArrayList<>();

    /** The search narrows the current listing; it never loads another folder. */
    private final ARXSearchField search = new ARXSearchField("ファイル名を検索", null);

    /** Notices and progress toasts shown only while the file manager is the visible activity. */
    private final List<ARXToast> fileToasts = new ArrayList<>();

    /** Running file operations whose progress notice is restored when the file manager returns. */
    private final List<FileTaskProgress> fileTasks = new ArrayList<>();

    /** Notices raised by background work while another activity was shown. */
    private final List<Runnable> pendingFileNotices = new ArrayList<>();

    private List<String> searchWords = List.of();

    /** Shown instead of the list when the query matches nothing in this folder. */
    private final JPanel noMatches = new JPanel(new java.awt.BorderLayout());

    private final FileTableModel tableModel = new FileTableModel();

    /** Header clicks cycle ascending, descending and back to the list's original order. */
    private final TableRowSorter<FileTableModel> sorter = new TableRowSorter<>(tableModel) {
        @Override
        public void toggleSortOrder(int column) {
            List<? extends SortKey> keys = getSortKeys();
            SortOrder current = keys.isEmpty() || keys.get(0).getColumn() != column ? null : keys.get(0).getSortOrder();
            if (current == null) {
                setSortKeys(List.of(new SortKey(column, SortOrder.ASCENDING)));
            } else if (current == SortOrder.ASCENDING) {
                setSortKeys(List.of(new SortKey(column, SortOrder.DESCENDING)));
            } else {
                setSortKeys(List.of());
            }
        }
    };

    private final FileTable table = new FileTable(tableModel);

    /** Applies the query to the detailed view; the icon views mirror the same rows. */
    private final RowFilter<FileTableModel, Integer> searchFilter = new RowFilter<>() {
        @Override
        public boolean include(RowFilter.Entry<? extends FileTableModel, ? extends Integer> row) {
            return FileSearch.matches(tableModel.entryAt(row.getIdentifier()).name(), searchWords);
        }
    };

    private long largestListedFile;

    /** The three explorer-style presentations of the same directory. */
    private enum View {
        DETAILS, CONTENT, TILES
    }

    private View view = View.DETAILS;

    private final ARXScrollPane listScroll = new ARXScrollPane(table);

    /** Shown instead of the list while the open folder has no entries. */
    private final JPanel emptyFolder = new EmptyFolderPane();

    /** Whether the last folder listing returned no entries. */
    private boolean folderEmpty;

    private JPanel homePanel;

    private final ARXSplitPane split;

    private JPanel homeContent;

    /** False while a home listing is in flight; the panel is only shown once it is complete. */
    private boolean homeReady;

    private List<JButton> fileActions = List.of();

    private JButton terminalButton;

    private ARXDialog deleteConfirmation;

    private final DefaultListModel<FileBrowser.Entry> entryListModel = new DefaultListModel<>();

    private final FileList contentList = new FileList(entryListModel);

    private final FileList tileList = new FileList(entryListModel);

    private final ARXButton back = toolbarButton(ActionId.FILE_BACK, Icons.chevron(true), this::goBack);

    private final ARXButton forward = toolbarButton(ActionId.FILE_FORWARD, Icons.chevron(), this::goForward);

    private final ARXButton up = toolbarButton(ActionId.FILE_UP, Icons.of("mdi:arrow-up"), this::goUp);

    private final ARXButton reload = toolbarButton(ActionId.FILE_REFRESH, Icons.refresh(), this::refresh);

    private final JLabel pathLabel = new ARXLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);

    private String fullPath = "";

    private final JLabel status = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED).padding(4, 10, 4, 10);

    private final JLabel capacity = new ARXLabel().font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED)
            .padding(4, 10, 4, 10);

    private final JPanel statusBar = new JPanel(new BorderLayout(8, 0));

    private long request;

    private boolean listingInProgress;

    private Path watchedFolder;

    private Thread folderWatcher;

    /** Keep watching the active folder even when no native window makes this panel showing. */
    private boolean monitoringChanges;

    /** Coalesces the watch service's wakeups onto the event dispatch thread. */
    private final AtomicBoolean folderRefreshPending = new AtomicBoolean();

    /** Batches bursts of filesystem changes and waits for any pending listing to finish. */
    private final Timer folderRefresh = new Timer(300, event -> {
        if (!listingInProgress) {
            refresh();
        } else {
            ((Timer) event.getSource()).restart();
        }
    });

    /**
     * The scroll offset and selection last seen at a location, kept separately for each tab.
     * {@code leadIndex} is the focused row within the visible order, so a selection which has since
     * disappeared can fall back to the row which took its place (or the previous row at the end)
     * instead of jumping back to the first entry.
     */
    private record ViewState(Point scroll, List<Path> selection, int leadIndex) {
    }

    private final Map<String, ViewState> viewStates = new HashMap<>();

    private FileTab lastTab;

    private FileLocation lastTabLocation;

    private String selectAfterGoingUp;

    public FileManagerPanel(Listener listener) {
        this.listener = listener;
        this.tabs = new FileTabs(this::tabsChanged);
        layout(new MigLayout("insets 0, hideMode 3")).background(Theme.BACKGROUND);
        listScroll.background(Theme.BACKGROUND);
        listScroll.setBorder(javax.swing.BorderFactory.createEmptyBorder());
        listScroll.getViewport().addChangeListener(event -> clearFileHover());
        split = new ARXSplitPane(JSplitPane.HORIZONTAL_SPLIT, tabPane(), filePane())
                .lineDivider().background(Theme.BACKGROUND).dividerSize(5)
                .resizeWeight(0.0).continuousLayout(true).border(null);
        split.addPropertyChangeListener(JSplitPane.DIVIDER_LOCATION_PROPERTY, event -> {
            if (split.isShowing()) {
                listener.dividerMoved(split.getDividerLocation());
            }
        });
        add(split, "grow, push");
        folderRefresh.setRepeats(false);
        addHierarchyListener(event -> {
            if ((event.getChangeFlags() & HierarchyEvent.SHOWING_CHANGED) != 0) {
                if (isShowing()) {
                    showRunningFileTasks();
                    showPendingFileNotices();
                } else {
                    clearFileHover();
                    hideFileToasts();
                }
                updateFolderWatch();
            }
        });
        tabsChanged();
        installKeys();
        installFileDrag();
        SHORTCUTS.onChange(this::buildHome);
        InspectorSupport.register(this);
    }

    /** Pane shortcuts: A goes to the parent, B and N walk the active tab's history. */
    private void installKeys() {
        ActionBindings<ActionId> actions = REGISTRY.on(this, ActionSurface.FILE_MANAGER,
                JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT,
                this::shortcutsActive)
                .bind(ActionId.FILE_UP, this::goUp)
                .bind(ActionId.FILE_BACK, this::goBack)
                .bind(ActionId.FILE_FORWARD, this::goForward)
                .bind(ActionId.FILE_REFRESH, () -> refresh())
                .bind(ActionId.FILE_SEARCH, this::focusSearch)
                .bind(ActionId.FILE_ADD_TAB, this::addTab)
                .bind(ActionId.FILE_NEW_FOLDER, this::newFolder)
                .bind(ActionId.FILE_NEW_FILE, this::newFile)
                .bind(ActionId.FILE_TOGGLE_FAVORITE, this::toggleSelectedFavorites)
                .bind(ActionId.FILE_COPY_NAME, () -> copySelectedPath(false))
                .bind(ActionId.FILE_COPY_PATH, () -> copySelectedPath(true))
                .bind(ActionId.FILE_OPEN_WITH, () -> openSelectedExternally(false))
                .bind(ActionId.FILE_SELECT_APP, () -> openSelectedExternally(true))
                .bind(ActionId.FILE_RUN_AS_ADMIN, this::runSelectedAsAdministrator)
                .bind(ActionId.FILE_COPY, () -> transfer(false))
                .bind(ActionId.FILE_COPY_TO_CLIPBOARD, this::copyToClipboard)
                .bind(ActionId.FILE_CUT_TO_CLIPBOARD, this::cutToClipboard)
                .bind(ActionId.FILE_PASTE, this::pasteFromClipboard)
                .bind(ActionId.FILE_MOVE, () -> transfer(true))
                .bind(ActionId.FILE_RENAME, this::renameSelected)
                .bind(ActionId.FILE_DELETE, this::deleteSelected)
                .bind(ActionId.FILE_COMPRESS, this::packSelected)
                .bind(ActionId.FILE_EXTRACT, this::extractSelected);
        actions.bind(ActionId.FILE_OPEN_TERMINAL, this::openTerminal);
        for (int key = 0; key <= 9; key++) {
            int slot = key;
            actions.bind(ActionId.valueOf("FILE_OPEN_FAVORITE_" + key), () -> goFavoriteByKey(slot));
        }
        for (JComponent list : List.of(table, contentList, tileList)) {
            REGISTRY.on(list, ActionSurface.FILE_MANAGER, JComponent.WHEN_FOCUSED, this::shortcutsActive)
                    .bind(ActionId.FILE_OPEN, this::openSelected)
                    .bind(ActionId.FILE_COPY_TO_CLIPBOARD, this::copyToClipboard)
                    .bind(ActionId.FILE_CUT_TO_CLIPBOARD, this::cutToClipboard)
                    .bind(ActionId.FILE_PASTE, this::pasteFromClipboard);
        }
    }

    /** Drags files out and moves them onto folders, including another pinned tab. */
    private void installFileDrag() {
        FileDragTransferHandler drag = new FileDragTransferHandler(this::draggedPaths,
                this::dropFolder,
                this::moveDropped,
                this::highlightDropTarget);
        // Swing rejects drag enablement in a headless JVM.
        if (!java.awt.GraphicsEnvironment.isHeadless()) {
            table.setDragEnabled(true);
            for (FileList list : List.of(contentList, tileList)) {
                list.setDragEnabled(true);
            }
        }
        table.setTransferHandler(drag);
        table.setDropMode(DropMode.ON);
        for (FileList list : List.of(contentList, tileList)) {
            list.setTransferHandler(drag);
            list.setDropMode(DropMode.ON);
        }
        tabList.setTransferHandler(drag);

        FileDragStart tableDrag = new FileDragStart(table, event -> table.rowAtPoint(event.getPoint()) >= 0);
        tableDrag.install();
        table.dragStart(tableDrag);
        for (FileList list : List.of(contentList, tileList)) {
            FileDragStart listDrag = new FileDragStart(list, event -> list.containsItem(event.getPoint()));
            listDrag.install();
            list.dragStart(listDrag);
        }
    }

    /** The paths selected in the view where the drag started. */
    private List<Path> draggedPaths(JComponent source) {
        List<Path> paths = new ArrayList<>();
        if (source == table) {
            for (int row : table.getSelectedRows()) {
                paths.add(entries.get(table.convertRowIndexToModel(row)).path());
            }
        } else if (source instanceof JList<?> list) {
            for (Object value : list.getSelectedValuesList()) {
                if (value instanceof FileBrowser.Entry entry) {
                    paths.add(entry.path());
                }
            }
        }
        return paths;
    }

    /** The real folder under a drag, or null when the drop would not move files anywhere. */
    private Path dropFolder(TransferHandler.TransferSupport support) {
        Component component = support.getComponent();
        Point point = support.getDropLocation().getDropPoint();
        if (component == tabList) {
            return tabFolder(point);
        }
        return listFolder(component, point);
    }

    private Path listFolder(Component component, Point point) {
        FileBrowser.Entry entry;
        if (component == table) {
            int row = table.rowAtPoint(point);
            if (row < 0) {
                return null;
            }
            entry = entries.get(table.convertRowIndexToModel(row));
        } else if (component instanceof JList<?> list) {
            int index = list.locationToIndex(point);
            if (index < 0 || !list.getCellBounds(index, index).contains(point)) {
                return null;
            }
            if (!(list.getModel().getElementAt(index) instanceof FileBrowser.Entry found)) {
                return null;
            }
            entry = found;
        } else {
            return null;
        }
        return entry.directory() && FileBrowser.archiveLocation(entry.path()) == null ? entry.path() : null;
    }

    private Path tabFolder(Point point) {
        Component hit = SwingUtilities.getDeepestComponentAt(tabList, point.x, point.y);
        while (hit != null && hit != tabList && !(hit instanceof ARXNavList.Row)) {
            hit = hit.getParent();
        }
        if (!(hit instanceof ARXNavList.Row row)) {
            return null;
        }
        int index = indexOfTab(row.key());
        if (index < 0) {
            return null;
        }
        FileTab tab = tabs.tabs().get(index);
        if (tab.isHome() || !(tab.current() instanceof FileLocation.Folder folder)) {
            return null;
        }
        return folder.path();
    }

    /** Moves dropped files into the folder, confirming once when a name already exists. */
    private void moveDropped(List<Path> sources, Path folder) {
        Path target = folder.toAbsolutePath().normalize();
        List<Path> movable = sources.stream()
                .map(path -> path.toAbsolutePath().normalize())
                .filter(path -> !target.equals(path.getParent()))
                .toList();
        if (movable.isEmpty()) {
            return;
        }
        boolean replace = movable.stream().anyMatch(path -> Files.exists(target.resolve(path.getFileName())));
        Runnable move = () -> startFileTask(operations.moveTask(movable, target, replace), "ファイルを移動中");
        if (replace) {
            new ARXDialog(this, new ARXLabel("同名の項目が既にあります。置換しますか？"))
                    .title("ファイル操作").focusConfirmation().confirm(move).show();
        } else {
            move.run();
        }
    }

    /** Highlights the pinned tab for the folder a drag would move its files into. */
    private void highlightDropTarget(Path folder) {
        ARXNavList.Row row = null;
        if (folder != null) {
            Path target = folder.toAbsolutePath().normalize();
            for (FileTab tab : tabs.tabs()) {
                if (!tab.isHome() && tab.current() instanceof FileLocation.Folder current
                        && target.equals(current.path().toAbsolutePath().normalize())) {
                    row = tabList.row(tab.id());
                    break;
                }
            }
        }
        tabList.setDropTarget(row);
    }

    /** Keeps the file manager's shortcuts out of text entry, menus, and confirmation dialogs. */
    private boolean shortcutsActive() {
        Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        return isShowing() && !(focus instanceof JTextComponent) && !table.isEditing()
                && (deleteConfirmation == null || !deleteConfirmation.content().isShowing())
                && MenuSelectionManager.defaultManager().getSelectedPath().length == 0;
    }

    private void openSelected() {
        List<Path> paths = selectedPaths();
        if (!paths.isEmpty()) {
            entries.stream().filter(entry -> entry.path().equals(paths.get(0))).findFirst().ifPresent(this::open);
        }
    }

    private void toggleSelectedFavorites() {
        List<Path> paths = selectedPaths();
        if (paths.isEmpty()) {
            return;
        }
        boolean add = !FavoriteFolders.contains(paths.get(0));
        for (Path path : paths) {
            if (FavoriteFolders.contains(path) != add) {
                FavoriteFolders.toggle(path);
            }
        }
        buildHome();
    }

    private void copySelectedPath(boolean fullPath) {
        List<Path> paths = selectedPaths();
        if (!paths.isEmpty()) {
            copyPath(paths.getFirst(), fullPath);
        }
    }

    private void openSelectedExternally(boolean chooseApp) {
        List<Path> paths = selectedPaths();
        if (paths.isEmpty()) {
            return;
        }
        if (chooseApp) {
            operations.chooseAppAndOpen(paths.get(0), this::reportOpenError);
        } else {
            for (Path path : paths) {
                operations.openExternally(path, this::reportOpenError);
            }
        }
    }

    private void runSelectedAsAdministrator() {
        for (Path path : selectedPaths()) {
            if (FileOperations.canRunAs(path)) {
                operations.runAs(path, this::reportOpenError);
            }
        }
    }

    /** A plain digit opens the favourite that was assigned to it. */
    private void goFavoriteByKey(int key) {
        Path folder = FavoriteFolders.folderForShortcut(key);
        if (folder != null) {
            openPath(folder);
        }
    }

    private void goUp() {
        FileTab tab = tabs.active();
        if (tab == null || !(tab.current() instanceof FileLocation.Folder folder)) {
            return;
        }
        FileBrowser.Up up = FileBrowser.up(folder.path());
        if (up != null) {
            selectAfterGoingUp = FileBrowser.displayPath(up.previous());
            tabs.navigate(up.directory());
        } else if (isFileSystemRoot(folder.path())) {
            tabs.navigate(FileLocation.Home.INSTANCE);
        }
    }

    /** A drive letter or a UNC share root: going up from either lands on the virtual HOME. */
    private static boolean isFileSystemRoot(Path path) {
        if (!System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows") || path
                .getParent() != null) {
            return false;
        }
        String text = path.toString();
        return text.matches("(?i)^[A-Za-z]:\\\\?$") || text.startsWith("\\\\");
    }

    private void goBack() {
        tabs.back();
    }

    private void goForward() {
        tabs.forward();
    }

    /** The vertical tab strip on the left: pinned folders, not a directory tree. */
    private JPanel tabPane() {
        var addTabButton = PRESENTATION.buttonFactory(ActionId.FILE_ADD_TAB, null, Icons.plus(), ARXButton.Variant.SECONDARY, this::addTab);
        ARXSectionListPanel panel = new ARXSectionListPanel("フォルダ", tabList.scrolled(), List.of(addTabButton)).padding(16, 16, 8, 16);
        panel.scroll().setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        installEmptyAreaDoubleClick(panel.scroll());
        // ARXSectionListPanel is non-opaque by default, so its colour would never be painted and
        // the area around the rows would show the parent's darker background in dark mode.
        panel.setOpaque(true);
        panel.setBackground(Theme.SIDEBAR);
        panel.setMinimumSize(new Dimension(180, 0));
        panel.setPreferredSize(new Dimension(WindowSettings.sidebarDivider(), 0));
        tabList.setOnSelect(key -> {
            int index = indexOfTab(key);
            if (index >= 0) {
                tabs.select(index);
            }
        });
        tabList.setMenu(row -> tabMenu(row.key()));
        tabList.setOnReorder((key, index) -> tabs.move(indexOfTab(key), index));
        return panel;
    }

    /**
     * Double-clicking the blank space below the pinned folders opens a new Home tab. Depending on
     * how many rows are present the click lands either on the scroll pane's view or on the viewport
     * itself, so both listeners are installed. The rows keep their own mouse listeners and do not
     * pass their clicks up to either of these targets.
     */
    private void installEmptyAreaDoubleClick(JScrollPane scroll) {
        JViewport viewport = scroll.getViewport();
        for (JComponent target : new JComponent[] {(JComponent) viewport.getView(), viewport}) {
            target.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseClicked(MouseEvent event) {
                    if (SwingUtilities.isLeftMouseButton(event) && event.getClickCount() == 2) {
                        tabs.addHome();
                    }
                }
            });
        }
    }

    private JPopupMenu tabMenu(String key) {
        int index = indexOfTab(key);
        return ARXContextMenu.of(m -> {
            m.menu(I.translate("Add folder tab")).action(this::addTab);
            if (index < 0) {
                return;
            }
            m.separator();
            Path folder = tabs.tabs().get(index).current().path();
            if (folder != null) {
                m.menu(I.translate(FavoriteFolders.contains(folder) ? "Remove from favorites" : "Add to favorites")).action(() -> {
                    FavoriteFolders.toggle(folder);
                    buildHome();
                });
                m.separator();
            }
            m.menu(I.translate("Rename tab")).action(() -> {
                String name = JOptionPane.showInputDialog(this, Translations.text("Tab name"), tabs.tabs().get(index).displayName());
                if (name != null) {
                    tabs.rename(index, name);
                }
            });
            m.menu(I.translate("Duplicate tab")).action(() -> tabs.duplicate(index));
            m.menu(I.translate("Move up")).disableWhen(index <= 0).action(() -> tabs.move(index, index - 1));
            m.menu(I.translate("Move down")).disableWhen(index >= tabs.tabs().size() - 1).action(() -> tabs.move(index, index + 1));
            m.separator();
            m.menu(I.translate("Remove tab")).action(() -> tabs.remove(index));
        });
    }

    private int indexOfTab(String key) {
        for (int i = 0; i < tabs.tabs().size(); i++) {
            if (tabs.tabs().get(i).id().equals(key)) {
                return i;
            }
        }
        return -1;
    }

    /** Adds a pinned folder as a tab; also used by drag-and-drop in a later phase. */
    public void addTab(Path folder) {
        tabs.add(folder);
    }

    /** Opens a favorite from the launcher, reusing an existing folder tab when possible. */
    public void openFavoriteTab(Path path) {
        if (Files.isDirectory(path) || PathUtil.isArchive(path)) {
            tabs.openFolder(path);
        } else {
            openPath(path);
        }
    }

    private void addTab() {
        ARXFileChooser chooser = new ARXFileChooser("fileManagerAddTab");
        chooser.setFileSelectionMode(ARXFileChooser.DIRECTORIES_ONLY);
        chooser.setDialogTitle("フォルダを選択");
        if (chooser.showOpenDialog(this) == ARXFileChooser.APPROVE_OPTION) {
            tabs.add(chooser.getSelectedFile().toPath());
        }
    }

    private static ARXButton toolbarButton(ActionId id, Icon icon, Runnable action) {
        ARXButton button = new ARXButton((String) null, icon, ARXButton.Variant.SECONDARY, action);
        PRESENTATION.registerTooltip(button, id);
        return button;
    }

    /** The right side: navigation bar and the detailed file table. */
    private JPanel filePane() {
        ARXFlexPanel panel = new ARXFlexPanel().vertical().gap(0).background(Theme.BACKGROUND);
        panel.setOpaque(true);
        panel.setMinimumSize(new Dimension(420, 0));
        JPanel bar = new ARXFlexPanel().gap(6).padding(6).background(Theme.BACKGROUND);
        bar.setOpaque(true);
        bar.setBorder(javax.swing.BorderFactory.createMatteBorder(0, 0, 1, 0, Theme.BORDER));
        for (JButton button : List.of(back, forward, up, reload)) {
            bar.add(button);
        }
        pathLabel.setPreferredSize(new Dimension(260, pathLabel.getPreferredSize().height));
        bar.add(pathLabel);

        ARXComboBox<String> views = new ARXComboBox<>(new String[] {"詳細表示", "コンテンツ表示", "並べて表示"});
        views.setFont(Theme.font(Font.PLAIN, 11));
        views.setPreferredSize(new Dimension(112, 26));
        views.setFocusable(false);
        views.addActionListener(event -> switchView(View.values()[views.getSelectedIndex()]));
        bar.add(Box.createHorizontalStrut(12));
        bar.add(views);

        bar.add(Box.createHorizontalStrut(12));
        search.setToolTipText(Translations.text("Search in this folder") + " (Ctrl+F)");
        search.setPreferredSize(new Dimension(170, search.getPreferredSize().height));
        search.getDocument().addDocumentListener(new javax.swing.event.DocumentListener() {
            @Override
            public void insertUpdate(javax.swing.event.DocumentEvent event) {
                applySearch();
            }

            @Override
            public void removeUpdate(javax.swing.event.DocumentEvent event) {
                applySearch();
            }

            @Override
            public void changedUpdate(javax.swing.event.DocumentEvent event) {
                applySearch();
            }
        });
        search.addActionListener(event -> {
            if (!visibleEntries().isEmpty()) {
                table.requestFocusInWindow();
                selectVisibleIndex(0);
            }
        });
        search.registerKeyboardAction(event -> clearSearch(), KeyStroke.getKeyStroke(java.awt.event.KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_FOCUSED);
        bar.add(search);

        bar.add(Box.createHorizontalStrut(12));
        terminalButton = toolbarButton(ActionId.FILE_OPEN_TERMINAL, Icons.of("mdi:console"), this::openTerminal);
        fileActions = List.of(
                terminalButton,
                toolbarButton(ActionId.FILE_NEW_FOLDER, Icons.of("mdi:folder-plus"), this::newFolder),
                toolbarButton(ActionId.FILE_NEW_FILE, Icons.of("mdi:file-plus"), this::newFile),
                toolbarButton(ActionId.FILE_COPY, Icons.clipboard(), () -> transfer(false)),
                toolbarButton(ActionId.FILE_MOVE, Icons.of("mdi:export"), () -> transfer(true)),
                toolbarButton(ActionId.FILE_RENAME, Icons.pencil(), this::renameSelected),
                toolbarButton(ActionId.FILE_DELETE, Icons.trash(), this::deleteSelected),
                toolbarButton(ActionId.FILE_COMPRESS, Icons.of("mdi:zip-box"), this::packSelected),
                toolbarButton(ActionId.FILE_EXTRACT, Icons.of("mdi:import"), this::extractSelected));
        for (JButton button : fileActions) {
            bar.add(button);
        }
        homePanel = homePane();
        JLabel noMatchLabel = new JLabel("該当する項目がありません");
        noMatchLabel.setFont(Theme.font(Font.PLAIN, 13));
        noMatchLabel.setForeground(Theme.MUTED);
        noMatches.setBackground(Theme.BACKGROUND);
        noMatches.add(noMatchLabel, BorderLayout.CENTER);
        applyListSettings();
        table.setShowGrid(false);
        table.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        table.setSelectionBackground(Theme.SELECTION);
        table.setSelectionForeground(Theme.TEXT);
        table.setRowSorter(sorter);
        installOpenActivation(table, event -> {
            int row = table.rowAtPoint(event.getPoint());
            return row < 0 ? null : entries.get(table.convertRowIndexToModel(row));
        });
        sorter.addRowSorterListener(event -> updateViews());
        contentList.setCellRenderer(new ContentRenderer());
        contentList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        tileList.setCellRenderer(new TileRenderer());
        tileList.setSelectionMode(ListSelectionModel.MULTIPLE_INTERVAL_SELECTION);
        tileList.setLayoutOrientation(JList.HORIZONTAL_WRAP);
        tileList.setVisibleRowCount(-1);
        installListOpenActions(contentList);
        installListOpenActions(tileList);
        installFileMenu(table, event -> {
            int row = table.rowAtPoint(event.getPoint());
            return row < 0 ? null : entries.get(table.convertRowIndexToModel(row));
        });
        installFileMenu(contentList, event -> entryAt(contentList, event));
        installFileMenu(tileList, event -> entryAt(tileList, event));
        panel.stretch(bar);
        panel.fill(listScroll);
        statusBar.add(status, BorderLayout.WEST);
        statusBar.add(capacity, BorderLayout.EAST);
        statusBar.setOpaque(true);
        statusBar.setBackground(Theme.BACKGROUND);
        statusBar.setBorder(javax.swing.BorderFactory.createMatteBorder(1, 0, 0, 0, Theme.BORDER));
        panel.stretch(statusBar);
        return panel;
    }

    /** Sets the position of the folder pane divider. */
    public void setDividerLocation(int location) {
        if (split.getDividerLocation() != location) {
            split.setDividerLocation(location);
        }
    }

    /** Applies the separately configurable file list font and row height. */
    public void applyListSettings() {
        FileListSettings settings = FileListSettings.get();
        Font font = settings.listFont();
        int rowHeight = settings.scaledRowHeight();
        table.setBackground(Theme.BACKGROUND);
        contentList.setBackground(Theme.BACKGROUND);
        tileList.setBackground(Theme.BACKGROUND);
        table.setFont(font);
        table.setRowHeight(rowHeight);
        table.fitColumns(largestListedFile);
        updateHorizontalScrollPolicy();
        contentList.setFont(font);
        contentList.setFixedCellHeight(Math.max(48, rowHeight + 20));
        tileList.setFont(font);
        tileList.setFixedCellWidth(TileRenderer.cellWidth(tileList, font));
        tileList.setFixedCellHeight(TileRenderer.cellHeight(tileList, font));
        table.revalidate();
        table.repaint();
        contentList.repaint();
        tileList.repaint();
    }

    /** Switches the presentation while keeping the same files selected. */
    private void switchView(View next) {
        if (view == next) {
            return;
        }
        List<Path> selected = selectedPaths();
        view = next;
        updateViewport();
        updateViews();
        restoreSelection(selected);
    }

    private void updateViewport() {
        FileTab active = tabs.active();
        boolean home = active != null && active.current() instanceof FileLocation.Home;
        if (home && !homeReady) {
            // Keep the current view until the drive listing arrives. Showing the home panel with
            // zero drives first and then adding the real cards makes the page lay out twice.
            return;
        }
        boolean noHit = !searchWords.isEmpty() && visibleEntries().isEmpty();
        Component target = home ? homePanel : noHit ? noMatches : folderEmpty ? emptyFolder : switch (view) {
        case DETAILS -> table;
        case CONTENT -> contentList;
        case TILES -> tileList;
        };
        Component previous = listScroll.getViewport().getView();
        if (previous != target) {
            Component focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
            boolean restoreFocus = focus == null || focus == previous || previous != null
                    && SwingUtilities.isDescendingFrom(focus, previous);
            listScroll.setViewportView(target);
            if (home) {
                // The home page has no text entry, so a leftover IME must not compose its keys.
                Ime.disable(homePanel);
            }
            if (restoreFocus) {
                focusFileView();
            }
        }
        updateHorizontalScrollPolicy();
    }

    private void updateHorizontalScrollPolicy() {
        listScroll.setHorizontalScrollBarPolicy(listScroll.getViewport().getView() == table
                ? JScrollPane.HORIZONTAL_SCROLLBAR_AS_NEEDED : JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
    }

    private JList<FileBrowser.Entry> activeList() {
        return view == View.TILES ? tileList : contentList;
    }

    /** Mirrors the sorted table rows into the models used by the two icon views. */
    private void updateViews() {
        List<FileBrowser.Entry> sorted = sortedEntries();
        entryListModel.clear();
        if (!sorted.isEmpty()) {
            entryListModel.addAll(sorted);
        }
    }

    private List<FileBrowser.Entry> sortedEntries() {
        List<FileBrowser.Entry> sorted = entries.stream().filter(entry -> FileSearch.matches(entry.name(), searchWords))
                .collect(java.util.stream.Collectors.toCollection(ArrayList::new));
        List<? extends SortKey> keys = sorter.getSortKeys();
        if (keys.isEmpty()) {
            return sorted;
        }
        sorted.sort((left, right) -> {
            for (SortKey key : keys) {
                int comparison = compare(left, right, key.getColumn());
                if (comparison != 0) {
                    return key.getSortOrder() == SortOrder.DESCENDING ? -comparison : comparison;
                }
            }
            return 0;
        });
        return sorted;
    }

    /** Re-reads the search box and narrows whichever view is showing. */
    private void applySearch() {
        searchWords = FileSearch.words(search.getText());
        sorter.setRowFilter(searchWords.isEmpty() ? null : searchFilter);
        updateViewport();
    }

    private void focusSearch() {
        search.requestFocusInWindow();
        search.selectAll();
    }

    private void clearSearch() {
        search.setText("");
        focusFileView();
    }

    /** Gives the displayed file view keyboard focus when the activity is shown. */
    public void focusFileView() {
        Component visibleView = listScroll.getViewport().getView();
        if (visibleView != null) {
            visibleView.requestFocusInWindow();
        }
    }

    private static int compare(FileBrowser.Entry left, FileBrowser.Entry right, int column) {
        return switch (column) {
        case 2 -> Long.compare(left.directory() ? 0 : left.size(), right.directory() ? 0 : right.size());
        case 3 -> Long.compare(left.modified(), right.modified());
        default -> left.name().compareToIgnoreCase(right.name());
        };
    }

    private void installListOpenActions(JList<FileBrowser.Entry> list) {
        installOpenActivation(list, event -> entryAt(list, event));
    }

    /** Opens entries by double-click, or folders and archives by single-click when configured. */
    private void installOpenActivation(JComponent component, Function<MouseEvent, FileBrowser.Entry> entryAt) {
        component.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (!SwingUtilities.isLeftMouseButton(event)) {
                    return;
                }
                FileBrowser.Entry entry = entryAt.apply(event);
                if (entry == null) {
                    return;
                }
                int clicks = event.getClickCount();
                if (clicks == 2 || clicks == 1 && FileSettings.openClickCount() == 1
                        && (entry.directory() || entry.archive())) {
                    open(entry);
                }
            }
        });
    }

    /** Right-click on any row in any view selects it and offers the same file actions. */
    private void installFileMenu(JComponent component, Function<MouseEvent, FileBrowser.Entry> entryAt) {
        component.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    openFileMenu(event, entryAt.apply(event));
                }
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    openFileMenu(event, entryAt.apply(event));
                }
            }
        });
    }

    /** The row under the pointer, or null for the blank space below the last item. */
    private FileBrowser.Entry entryAt(JList<FileBrowser.Entry> list, MouseEvent event) {
        int index = list.locationToIndex(event.getPoint());
        if (index < 0) {
            return null;
        }
        Rectangle bounds = list.getCellBounds(index, index);
        return bounds == null || !bounds.contains(event.getPoint()) ? null : entryListModel.get(index);
    }

    /** Keeps a multi-selection intact, but moves a single selection to the right-clicked row. */
    private void openFileMenu(MouseEvent event, FileBrowser.Entry entry) {
        if (entry == null) {
            folderMenu().show(event.getComponent(), event.getX(), event.getY());
            return;
        }
        if (!selectedPaths().contains(entry.path())) {
            restoreSelection(List.of(entry.path()));
        }
        fileMenu(entry).show(event.getComponent(), event.getX(), event.getY());
    }

    /** The blank-area menu acts on the current directory. */
    private JPopupMenu folderMenu() {
        Path terminalDirectory = terminalLocation();
        return ARXContextMenu.of(m -> {
            if (terminalDirectory != null) {
                addExplorerMenuItem(m, terminalDirectory);
                fileMenuItem(m, ActionId.FILE_OPEN_TERMINAL, Icons.of("mdi:console"))
                        .action(() -> listener.openTerminal(terminalDirectory));
                m.separator();
            }
            fileMenuItem(m, ActionId.FILE_NEW_FOLDER, Icons.of("mdi:folder-plus")).action(this::newFolder);
            fileMenuItem(m, ActionId.FILE_NEW_FILE, Icons.of("mdi:file-plus")).action(this::newFile);
            fileMenuItem(m, ActionId.FILE_PASTE, null).action(this::pasteFromClipboard);
            m.separator();
            fileMenuItem(m, ActionId.FILE_REFRESH, Icons.refresh()).action(this::refresh);
        });
    }

    private JPopupMenu fileMenu(FileBrowser.Entry entry) {
        Path path = entry.path();
        boolean openInToyBox = entry.directory() || entry.archive() || PathUtil.isSupported(path);
        return ARXContextMenu.of(m -> {
            m.menu(I.translate(ActionId.FILE_OPEN.label()), Icons.of("mdi:file"), open -> {
                if (openInToyBox) {
                    open.menu(I.translate("Open in ToyBox"))
                            .shortcut(PRESENTATION.shortcutText(ActionId.FILE_OPEN))
                            .action(() -> open(entry));
                }
                addExplorerMenuItem(open, path);
                if (!entry.directory()) {
                    String keys = openInToyBox ? PRESENTATION.shortcutText(ActionId.FILE_OPEN_WITH)
                            : PRESENTATION.shortcutText(ActionId.FILE_OPEN, ActionId.FILE_OPEN_WITH);
                    open.menu(I.translate(ActionId.FILE_OPEN_WITH.label())).shortcut(keys)
                            .action(() -> operations.openExternally(path, this::reportOpenError));
                    if (FileOperations.canChooseApp()) {
                        fileMenuItem(open, ActionId.FILE_SELECT_APP, null)
                                .action(() -> operations.chooseAppAndOpen(path, this::reportOpenError));
                    }
                    if (FileOperations.canRunAs(path)) {
                        fileMenuItem(open, ActionId.FILE_RUN_AS_ADMIN, null)
                                .action(() -> operations.runAs(path, this::reportOpenError));
                    }
                }
            });
            m.separator();
            if (entry.directory() && !entry.archive() && terminalLocation() != null) {
                fileMenuItem(m, ActionId.FILE_OPEN_TERMINAL, Icons.of("mdi:console"))
                        .action(() -> listener.openTerminal(path));
                m.separator();
            }
            fileMenuItem(m, ActionId.FILE_NEW_FOLDER, Icons.of("mdi:folder-plus")).action(this::newFolder);
            fileMenuItem(m, ActionId.FILE_NEW_FILE, Icons.of("mdi:file-plus")).action(this::newFile);
            m.separator();
            m.menu(I.translate("Copy path"), Icons.clipboard(), copy -> {
                fileMenuItem(copy, ActionId.FILE_COPY_NAME, null).action(() -> copyPath(path, false));
                fileMenuItem(copy, ActionId.FILE_COPY_PATH, null).action(() -> copyPath(path, true));
            });
            fileMenuItem(m, ActionId.FILE_COPY, Icons.folder()).action(() -> transfer(false));
            fileMenuItem(m, ActionId.FILE_COPY_TO_CLIPBOARD, Icons.clipboard()).action(this::copyToClipboard);
            fileMenuItem(m, ActionId.FILE_CUT_TO_CLIPBOARD, null).action(this::cutToClipboard);
            fileMenuItem(m, ActionId.FILE_PASTE, null).action(this::pasteFromClipboard);
            fileMenuItem(m, ActionId.FILE_MOVE, Icons.of("mdi:export"))
                    .action(() -> transfer(true));
            fileMenuItem(m, ActionId.FILE_RENAME, Icons.pencil()).action(this::renameSelected);
            fileMenuItem(m, ActionId.FILE_DELETE, Icons.trash()).action(this::deleteSelected);
            m.separator();
            fileMenuItem(m, ActionId.FILE_COMPRESS, Icons.of("mdi:zip-box"))
                    .action(this::packSelected);
            if (entry.archive()) {
                fileMenuItem(m, ActionId.FILE_EXTRACT, Icons.of("mdi:import")).action(this::extractSelected);
            }
            m.separator();
            boolean favorite = FavoriteFolders.contains(path);
            m.menu(I.translate(favorite ? "Remove from favorites" : "Add to favorites"), Icons.star(14, Theme.GOLD, favorite))
                    .shortcut(PRESENTATION.shortcutText(ActionId.FILE_TOGGLE_FAVORITE)).action(() -> {
                        FavoriteFolders.toggle(path);
                        buildHome();
                    });
        });
    }

    private void addExplorerMenuItem(ARXContextMenu menu, Path path) {
        if (FileOperations.canOpenInExplorer() && FileBrowser.archiveLocation(path) == null) {
            menu.menu(I.translate("Open in File Explorer"), Icons.folder())
                    .action(() -> operations.openInExplorer(path, this::reportOpenError));
        }
    }

    private void openTerminal() {
        Path current = terminalLocation();
        if (current == null) return;
        List<FileBrowser.Entry> selected = selectedEntries();
        FileBrowser.Entry chosen = selected.size() == 1 ? selected.getFirst() : null;
        Path directory = chosen != null && chosen.directory() && !chosen.archive() ? chosen.path() : current;
        listener.openTerminal(directory);
    }

    /** Current path only; an archive-backed filesystem is virtual, not a shell working directory. */
    private Path terminalLocation() {
        FileTab active = tabs.active();
        if (active == null || !(active.current() instanceof FileLocation.Folder folder)
                || FileBrowser.archiveLocation(folder.path()) != null || PathUtil.isArchive(folder.path())) return null;
        return folder.path();
    }

    /** The active folder suitable for a shell, or null when the tab shows a virtual location. */
    public Path terminalDirectory() {
        return terminalLocation();
    }

    private static ARXContextMenu.MenuEntry fileMenuItem(ARXContextMenu menu, ActionId action, Icon icon) {
        return menu.menu(I.translate(action.label()), icon).shortcut(PRESENTATION.shortcutText(action));
    }

    /** Copies a name or full path as text, including the containing archive for virtual entries. */
    private void copyPath(Path path, boolean fullPath) {
        try {
            Path name = path.getFileName();
            String text = fullPath ? FileBrowser.displayPath(path.toAbsolutePath()) : name == null ? path.toString() : name.toString();
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(text), null);
        } catch (Exception e) {
            JOptionPane.showMessageDialog(this, Translations.text("Could not copy to the clipboard") + ": "
                    + e.getMessage(), Translations.text("Files"), JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Reports a failed launch from either of the file's open actions. */
    private void reportOpenError(Exception error) {
        if (error == null) {
            return;
        }
        JOptionPane.showMessageDialog(this, Translations.text("Could not open the file") + ": "
                + error.getMessage(), Translations.text("Files"), JOptionPane.ERROR_MESSAGE);
    }

    /** Opens a remembered path: folders navigate, files and archives open normally. */
    private void openPath(Path path) {
        String name = path.getFileName() == null ? path.toString() : path.getFileName().toString();
        open(new FileBrowser.Entry(path, name, Files.isDirectory(path), PathUtil.isArchive(path), 0, 0, ""));
    }

    private boolean restoreSelection(List<Path> paths) {
        if (paths.isEmpty()) {
            return false;
        }
        Set<Path> wanted = new HashSet<>(paths);
        boolean found = false;
        if (view == View.DETAILS) {
            table.clearSelection();
            for (int row = 0; row < table.getRowCount(); row++) {
                int model = table.convertRowIndexToModel(row);
                if (wanted.contains(entries.get(model).path())) {
                    table.addRowSelectionInterval(row, row);
                    found = true;
                }
            }
        } else {
            JList<FileBrowser.Entry> list = activeList();
            list.clearSelection();
            for (int index = 0; index < entryListModel.size(); index++) {
                if (wanted.contains(entryListModel.get(index).path())) {
                    list.addSelectionInterval(index, index);
                    found = true;
                }
            }
        }
        return found;
    }

    /** The entries in the order the active view displays them. */
    private List<FileBrowser.Entry> visibleEntries() {
        if (view == View.DETAILS) {
            List<FileBrowser.Entry> visible = new ArrayList<>(table.getRowCount());
            for (int row = 0; row < table.getRowCount(); row++) {
                visible.add(entries.get(table.convertRowIndexToModel(row)));
            }
            return visible;
        }
        List<FileBrowser.Entry> visible = new ArrayList<>(entryListModel.size());
        for (int index = 0; index < entryListModel.size(); index++) {
            visible.add(entryListModel.get(index));
        }
        return visible;
    }

    /** The index of the focused (lead) row in the visible order, or -1 when nothing is focused. */
    private int leadSelectionIndex() {
        if (view == View.DETAILS) {
            int lead = table.getSelectionModel().getLeadSelectionIndex();
            if (lead < 0 || lead >= table.getRowCount()) {
                return -1;
            }
            FileBrowser.Entry focused = entries.get(table.convertRowIndexToModel(lead));
            return visibleEntries().indexOf(focused);
        }
        return activeList().getLeadSelectionIndex();
    }

    /** Selects and focuses the entry at the given visible index, clamped into range. */
    private void selectVisibleIndex(int index) {
        int count = view == View.DETAILS ? table.getRowCount() : entryListModel.size();
        if (count == 0) {
            return;
        }
        int target = Math.max(0, Math.min(count - 1, index));
        if (view == View.DETAILS) {
            table.clearSelection();
            table.addRowSelectionInterval(target, target);
            table.getSelectionModel().setLeadSelectionIndex(target);
        } else {
            JList<FileBrowser.Entry> list = activeList();
            list.clearSelection();
            list.addSelectionInterval(target, target);
            list.getSelectionModel().setLeadSelectionIndex(target);
        }
    }

    private void open(int row) {
        if (row < 0 || row >= entries.size()) {
            return;
        }
        open(entries.get(row));
    }

    private void open(FileBrowser.Entry entry) {
        if (entry.directory() || entry.archive()) {
            tabs.navigate(entry.path());
            return;
        }
        if (PathUtil.isSupported(entry.path())) {
            List<Path> paths = visibleMediaPaths();
            int start = paths.indexOf(entry.path());
            if (start >= 0) {
                listener.openMedia(paths, start);
            } else {
                listener.openMedia(List.of(entry.path()), 0);
            }
        } else {
            operations.openExternally(entry.path(), this::reportOpenError);
        }
    }

    private List<Path> visibleMediaPaths() {
        boolean details = view == View.DETAILS;
        int count = details ? table.getRowCount() : entryListModel.size();
        List<Path> paths = new ArrayList<>();
        for (int row = 0; row < count; row++) {
            FileBrowser.Entry entry = details ? entries.get(table.convertRowIndexToModel(row)) : entryListModel.get(row);
            if (!entry.directory() && !entry.archive() && PathUtil.isSupported(entry.path())) {
                paths.add(entry.path());
            }
        }
        return paths;
    }

    private void tabsChanged() {
        String selection = selectAfterGoingUp;
        selectAfterGoingUp = null;
        tabList.clear();
        for (FileTab tab : tabs.tabs()) {
            Path path = tab.current().path();
            FileBrowser.Up parent = path == null ? null : FileBrowser.up(path);
            ARXNavList.Row row = tabList.add(tab.id(), tab.displayName(), locationIcon(path));
            row.setSubtitle(parent == null ? null : FileBrowser.displayPath(parent.directory()));
            row.setToolTipText(path == null ? "HOME" : FileBrowser.displayPath(path));
            String id = tab.id();
            row.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseReleased(MouseEvent event) {
                    if (event.getButton() == MouseEvent.BUTTON2) {
                        int index = indexOfTab(id);
                        if (index >= 0) {
                            tabs.remove(index);
                        }
                    }
                }
            });
        }
        FileTab active = tabs.active();
        if (active != null) {
            tabList.setSelected(active.id());
        }
        boolean home = active != null && active.current() instanceof FileLocation.Home;
        back.setEnabled(active != null && active.canBack());
        forward.setEnabled(active != null && active.canForward());
        up.setEnabled(active != null && active.current() instanceof FileLocation.Folder folder
                && (FileBrowser.up(folder.path()) != null || isFileSystemRoot(folder.path())));
        for (JButton button : fileActions) {
            button.setEnabled(!home);
        }
        FileLocation location = active == null ? null : active.current();
        if (terminalButton != null) terminalButton.setEnabled(terminalLocation() != null);
        boolean focusFiles = location instanceof FileLocation.Folder && !location.equals(lastTabLocation);
        refresh(selection);
        lastTab = active;
        lastTabLocation = location;
        updateFolderWatch();
        if (focusFiles) {
            focusFileView();
        }
    }

    private static Icon locationIcon(Path path) {
        if (path == null) {
            return Icons.of("mdi:home", 16, Theme.MUTED);
        }
        if (FileBrowser.archiveLocation(path) != null || (PathUtil.isArchive(path) && Files.isRegularFile(path))) {
            return Icons.of("mdi:zip-box", 16, Theme.MUTED);
        }
        return Icons.folder(16, Theme.MUTED);
    }

    private List<Path> selectedPaths() {
        return selectedEntries().stream().map(FileBrowser.Entry::path).toList();
    }

    private List<FileBrowser.Entry> selectedEntries() {
        List<FileBrowser.Entry> selected = new ArrayList<>();
        FileTab active = tabs.active();
        if (active != null && active.current() instanceof FileLocation.Home) {
            return selected;
        }
        if (view == View.DETAILS) {
            for (int row : table.getSelectedRows()) {
                selected.add(entries.get(table.convertRowIndexToModel(row)));
            }
        } else {
            for (int index : activeList().getSelectedIndices()) {
                selected.add(entryListModel.get(index));
            }
        }
        return selected;
    }

    private void transfer(boolean move) {
        List<FileBrowser.Entry> entries = selectedEntries();
        if (entries.isEmpty()) {
            return;
        }
        TransferDialog.show(this, entries, move, currentFolderPath(), this::executeTransfer);
    }

    /** Runs the plan confirmed in the transfer dialog, using the byte-progress fast path when it applies. */
    private void executeTransfer(FileTransfer.Plan plan) {
        boolean move = plan.mode() == FileTransfer.Mode.MOVE;
        Transfer.Mode mode = move ? Transfer.Mode.MOVE : Transfer.Mode.COPY;
        Transfer transfer = plan.fastPath()
                ? FileOperations.transfer(plan.sources(), plan.destination(), mode, plan.replace())
                : FileOperations.transfer(plan.sources(), plan.destinations(), mode, plan.replace());
        startFileTask(operations.transferTask(move ? "ファイルを移動" : "ファイルをコピー", transfer),
                move ? "ファイルを移動中" : "ファイルをコピー中", state -> switch (state) {
                case SUCCEEDED -> move ? "ファイルを移動しました" : "ファイルをコピーしました";
                case FAILED -> move ? "ファイルを移動できませんでした" : "ファイルをコピーできませんでした";
                case CANCELLED -> move ? "ファイルの移動をキャンセルしました" : "ファイルのコピーをキャンセルしました";
                default -> null;
                }, () -> {
                    if (plan.openDestination()) {
                        openFavoriteTab(plan.destination());
                    }
                }, error -> retryFailed(plan, error), () -> details(transfer));
    }

    /** How many candidates per state are enough to fill the expanded notice's capped list. */
    private static final int DETAIL_CANDIDATES = 32;

    /**
     * The per-file rows behind an expanded transfer notice. Finished and skipped rows drop out as
     * they complete, so the list and its remaining count show only work still outstanding. Only a
     * small selection per state is formatted; a queue of tens of thousands stays a count, not rows.
     */
    private static ARXToast.DetailSnapshot details(Transfer transfer) {
        List<ARXToast.Detail> moving = new ArrayList<>();
        List<ARXToast.Detail> waiting = new ArrayList<>();
        List<ARXToast.Detail> failed = new ArrayList<>();
        Transfer.Units snapshot = transfer.units(DETAIL_CANDIDATES);
        for (Transfer.Unit unit : snapshot.units()) {
            if (unit.state() == Transfer.Unit.State.DONE || unit.state() == Transfer.Unit.State.SKIPPED) {
                continue;
            }
            List<ARXToast.Detail> bucket = switch (unit.state()) {
            case RUNNING -> moving;
            case QUEUED -> waiting;
            case FAILED -> failed;
            case SKIPPED, DONE -> null;
            };
            if (bucket != null && bucket.size() < DETAIL_CANDIDATES) {
                String value = unit.size() > 0
                        ? SizeFormat.format(unit.transferred()) + " / " + SizeFormat.format(unit.size())
                        : unit.state() == Transfer.Unit.State.FAILED ? "失敗" : "";
                bucket.add(new ARXToast.Detail(unit.source().name(), value, unit.percent(), switch (unit.state()) {
                case QUEUED -> ARXToast.Detail.State.WAITING;
                case RUNNING -> ARXToast.Detail.State.MOVING;
                case DONE -> ARXToast.Detail.State.DONE;
                case SKIPPED -> ARXToast.Detail.State.SKIPPED;
                case FAILED -> ARXToast.Detail.State.FAILED;
                }));
            }
        }
        List<ARXToast.Detail> details = new ArrayList<>(moving);
        details.addAll(waiting);
        details.addAll(failed);

        return new ARXToast.DetailSnapshot(details, snapshot.total() - snapshot.done() - snapshot.skipped());
    }

    /**
     * Offers to send again the files a transfer could not, after a share dropped them. Clicking the
     * notice is the answer; ignoring it leaves the arrived files where they are.
     */
    private void retryFailed(FileTransfer.Plan plan, Throwable error) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (cause instanceof FileOperations.TransferException failure) {
                I.warn("danaan", failure);
                Throwable reason = failure.getCause();
                String causeText = reason != null && reason.getMessage() != null && !reason.getMessage().isBlank()
                        ? "\n原因: " + reason.getMessage() : "";
                fileNotice(() -> fileToast().onClick(() -> startFileTask(operations.retryTask(plan, failure),
                        "失敗した分を再試行")).show(ARXToast.Severity.WARNING,
                                failure.getMessage() + causeText + "\nクリックで " + failure.count() + " 件だけ再試行します。"));
                return;
            }
        }
    }

    /** The folder being browsed, or null on the home page. */
    private Path currentFolderPath() {
        FileTab active = tabs.active();
        return active != null && active.current() instanceof FileLocation.Folder folder ? folder.path() : null;
    }

    private void copyToClipboard() {
        List<Path> paths = selectedPaths();
        if (paths.isEmpty()) return;
        if (paths.stream().anyMatch(path -> FileBrowser.archiveLocation(path) != null)) {
            fileToast().show(ARXToast.Severity.WARNING, "アーカイブ内の項目はコピーできません。");
            return;
        }
        try { FileClipboard.copy(java.awt.Toolkit.getDefaultToolkit().getSystemClipboard(), paths); }
        catch (Exception e) { fileToast().show(ARXToast.Severity.ERROR, "クリップボードへコピーできませんでした。"); }
    }

    private void cutToClipboard() {
        List<Path> paths = selectedPaths();
        if (paths.isEmpty()) return;
        if (paths.stream().anyMatch(path -> FileBrowser.archiveLocation(path) != null)) {
            fileToast().show(ARXToast.Severity.WARNING, "アーカイブ内の項目は切り取りできません。");
            return;
        }
        try { FileClipboard.cut(Toolkit.getDefaultToolkit().getSystemClipboard(), paths); }
        catch (Exception e) { fileToast().show(ARXToast.Severity.ERROR, "クリップボードへ切り取りできませんでした。"); }
    }

    private void pasteFromClipboard() {
        FileTab active = tabs.active();
        if (active == null || !(active.current() instanceof FileLocation.Folder folder)) return;
        Path target = folder.path();
        if (FileBrowser.archiveLocation(target) != null) {
            fileToast().show(ARXToast.Severity.WARNING, "アーカイブ内には貼り付けできません。");
            return;
        }
        try {
            var clipboard = Toolkit.getDefaultToolkit().getSystemClipboard();
            var transferable = clipboard.getContents(null);
            if (transferable == null) {
                fileToast().show(ARXToast.Severity.WARNING, "クリップボードにファイルがありません。");
                return;
            }
            if (!transferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) {
                // A copied picture has no file list; save it as a PNG in the current folder.
                BufferedImage image = ClipboardImage.read(transferable);
                if (image == null) {
                    fileToast().show(ARXToast.Severity.WARNING, "クリップボードにファイルがありません。");
                    return;
                }
                if (!Files.isDirectory(target)) {
                    fileToast().show(ARXToast.Severity.ERROR, "貼り付け先フォルダがありません。");
                    return;
                }
                operations.saveClipboardImage(image, target, saved -> {
                    if (saved == null) {
                        fileNotice(() -> fileToast().show(ARXToast.Severity.ERROR, "画像を貼り付けられませんでした。"));
                    } else {
                        selectCreated(target, List.of(saved));
                    }
                });
                return;
            }
            boolean cut = FileClipboard.isCut(transferable);
            List<Path> sources = FileClipboard.read(transferable);
            if (sources.isEmpty()) {
                return;
            }
            boolean collision = false;
            boolean renamed = false;
            Path destination = target.toAbsolutePath().normalize();
            List<Path> outputs = new ArrayList<>();
            Set<Path> reserved = new HashSet<>();
            if (!Files.isDirectory(target)) {
                fileToast().show(ARXToast.Severity.ERROR, "貼り付け先フォルダがありません。");
                return;
            }
            for (Path source : sources) {
                if (!source.getFileSystem().equals(target.getFileSystem()) || !Files.exists(source)
                        || source.getFileName() == null) {
                    fileToast().show(ARXToast.Severity.ERROR, "コピー元のパスが無効です。");
                    return;
                }
                Path normalized = source.toAbsolutePath().normalize();
                Path output = destination.resolve(source.getFileName()).normalize();
                if (normalized.equals(output)) {
                    if (cut) {
                        fileToast().show(ARXToast.Severity.WARNING, "切り取った項目は同じフォルダに貼り付けできません。");
                        return;
                    }
                    output = uniqueCopyPath(source, destination, reserved);
                    renamed = true;
                } else if (normalized.equals(destination) || destination.startsWith(normalized)) {
                    fileToast().show(ARXToast.Severity.WARNING, "コピー元またはその配下には貼り付けできません。");
                    return;
                }
                if (FileBrowser.archiveLocation(source) != null) {
                    fileToast().show(ARXToast.Severity.WARNING, "アーカイブ内の項目は貼り付けできません。");
                    return;
                }
                if (Files.exists(output)) {
                    collision = true;
                }
                outputs.add(output);
            }
            boolean hasCollision = collision;
            boolean hasRenamed = renamed;
            List<Path> destinations = List.copyOf(outputs);
            Runnable paste = () -> startClipboardPaste(sources, destinations, target, cut, hasRenamed, hasCollision,
                    clipboard, transferable);
            if (hasCollision) {
                new ARXDialog(this, new ARXLabel("同名の項目が既にあります。置換しますか？"))
                        .title("ファイル操作").focusConfirmation().confirm(paste).show();
            } else {
                paste.run();
            }
        } catch (Exception e) {
            fileToast().show(ARXToast.Severity.WARNING, "クリップボードにファイルがありません。");
        }
    }

    private Path uniqueCopyPath(Path source, Path destination, Set<Path> reserved) {
        String name = source.getFileName().toString();
        String extension = "";
        if (Files.isRegularFile(source)) {
            int dot = name.lastIndexOf('.');
            if (dot > 0 && dot < name.length() - 1) {
                extension = name.substring(dot);
                name = name.substring(0, dot);
            }
        }
        String stem = name + " - コピー";
        Path candidate = destination.resolve(stem + extension).normalize();
        for (int suffix = 2; Files.exists(candidate) || reserved.contains(candidate); suffix++) {
            candidate = destination.resolve(stem + " (" + suffix + ")" + extension).normalize();
        }
        reserved.add(candidate);
        return candidate;
    }

    private void startClipboardPaste(List<Path> sources, List<Path> destinations, Path target, boolean cut,
            boolean renamed, boolean replace, java.awt.datatransfer.Clipboard clipboard,
            java.awt.datatransfer.Transferable transferable) {
        Task<?> task;
        if (renamed) {
            task = operations.copyAsTask(sources, destinations, replace);
        } else if (cut) {
            task = operations.moveTask(sources, target, true);
        } else {
            task = operations.copyTask(sources, target, true);
        }
        startFileTask(task, cut ? "ファイルを移動中" : "ファイルをコピー中", () -> {
            if (cut) {
                try {
                    FileClipboard.clearIfSame(clipboard, transferable);
                } catch (IllegalStateException ignored) {
                    // Keep clipboard contents if the system clipboard is temporarily busy.
                }
            }
        });
    }

    private void renameSelected() {
        List<FileRename.Item> items = selectedEntries().stream()
                .map(entry -> new FileRename.Item(entry.path(), entry.directory())).toList();
        if (items.isEmpty()) {
            return;
        }
        List<FileRename.Change> changes = RenameDialog.show(this, items);
        if (!changes.isEmpty()) {
            startFileTask(operations.renameTask(changes, listener::renameFiles), Translations.text("Rename"));
        }
    }

    /** Creates a folder in the current directory and selects it once it appears. */
    private void newFolder() {
        createNewItem(NewItemDialog.Kind.FOLDER);
    }

    /** Creates an empty file in the current directory and selects it once it appears. */
    private void newFile() {
        createNewItem(NewItemDialog.Kind.FILE);
    }

    private void createNewItem(NewItemDialog.Kind kind) {
        FileTab active = tabs.active();
        if (active == null || !(active.current() instanceof FileLocation.Folder folder)) {
            return;
        }
        Path parent = folder.path();
        if (FileBrowser.archiveLocation(parent) != null) {
            fileToast().show(ARXToast.Severity.WARNING, kind == NewItemDialog.Kind.FILE
                    ? "アーカイブ内にはファイルを作成できません。"
                    : "アーカイブ内にはフォルダを作成できません。");
            return;
        }
        NewItemDialog.show(this, parent, kind,
                selected -> selected == NewItemDialog.Kind.FILE ? uniqueFileName(parent) : uniqueFolderName(parent),
                FileManagerPanel::folderNameProblem, (selectedKind, targets, completed) -> {
                    java.util.function.Consumer<Exception> done = error -> {
                        if (error == null) {
                            selectCreated(parent, targets);
                        }
                        completed.accept(error);
                    };
                    if (selectedKind == NewItemDialog.Kind.FILE) {
                        operations.createFiles(targets, done);
                    } else {
                        operations.createDirectories(targets, done);
                    }
                });
    }

    private void selectCreated(Path parent, List<Path> targets) {
        Path selection = targets.stream()
                .filter(target -> parent.equals(target.getParent()))
                .findFirst().orElse(null);
        if (selection == null) {
            refresh();
        } else {
            refresh(FileBrowser.displayPath(selection));
        }
    }

    private static String uniqueFileName(Path parent) {
        String base = Translations.text("New file");
        String extension = ".txt";
        String name = base + extension;
        for (int suffix = 2; Files.exists(parent.resolve(name)); suffix++) {
            name = base + " (" + suffix + ")" + extension;
        }
        return name;
    }

    private static String uniqueFolderName(Path parent) {
        String base = Translations.text("New folder");
        String name = base;
        for (int suffix = 2; Files.exists(parent.resolve(name)); suffix++) {
            name = base + " (" + suffix + ")";
        }
        return name;
    }

    /** Windows itself rejects these names, so catch them before createDirectory reports a vague error. */
    private static String folderNameProblem(String name) {
        if (name.isEmpty()) {
            return "フォルダ名を入力してください。";
        }
        if (name.equals(".") || name.equals("..")) {
            return "この名前は使用できません。";
        }
        if (name.endsWith(".")) {
            return "名前の末尾にピリオドは使用できません。";
        }
        if (name.matches(".*[\\\\/:*?\"<>|\\p{Cntrl}].*")) {
            return "名前に使用できない文字が含まれています。";
        }
        String stem = name.split("\\.", 2)[0].toUpperCase(Locale.ROOT);
        if (stem.matches("CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9]")) {
            return "この名前は予約されています。";
        }
        return null;
    }

    private void deleteSelected() {
        List<FileBrowser.Entry> selected = selectedEntries();
        if (selected.isEmpty()) {
            return;
        }
        List<Path> paths = selected.stream().map(FileBrowser.Entry::path).toList();
        String subject;
        if (paths.size() == 1) {
            Path path = paths.get(0);
            Path name = path.getFileName();
            subject = "「" + (name == null ? path.toString() : name.toString()) + "」";
        } else {
            subject = paths.size() + " 件";
        }
        deleteConfirmation = DeleteDialog.show(this, selected, () -> startFileTask(
                operations.deleteTask(paths, (path, error) -> DeleteFailureDialog.choose(this, path, error)),
                subject + "を削除中", state -> switch (state) {
                case SUCCEEDED -> subject + "を削除しました";
                case FAILED -> subject + "を削除できませんでした";
                case CANCELLED -> subject + "の削除をキャンセルしました";
                default -> null;
                }, () -> {
                }, error -> {
                }, null));
    }

    private void packSelected() {
        List<Path> sources = selectedPaths();
        if (sources.isEmpty()) {
            return;
        }
        ARXFileChooser chooser = new ARXFileChooser("fileManagerZip");
        chooser.setDialogTitle("ZIPファイルを保存");
        chooser.setFileFilter(new FileNameExtensionFilter("ZIPアーカイブ", "zip"));
        if (chooser.showSaveDialog(this) != ARXFileChooser.APPROVE_OPTION) {
            return;
        }
        Path archive = chooser.getSelectedFile().toPath();
        if (!archive.toString().toLowerCase(Locale.ROOT).endsWith(".zip")) {
            archive = Path.of(archive + ".zip");
        }
        startFileTask(operations.packTask(sources, archive), "圧縮");
    }

    private void extractSelected() {
        List<FileBrowser.Entry> selected = selectedEntries();
        if (selected.size() != 1 || !PathUtil.isArchive(selected.get(0).path())) {
            JOptionPane.showMessageDialog(this, "アーカイブを1つ選んでください。", "ファイル", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        ExtractDialog.show(this, selected.get(0), this::executeExtract);
    }

    /** Runs the extraction confirmed in the dialog, opening the destination when requested. */
    private void executeExtract(ExtractDialog.Plan plan) {
        String archive = plan.archive().getFileName() == null ? plan.archive().toString()
                : plan.archive().getFileName().toString();
        startFileTask(operations.extractTask(plan.archive(), plan.destination()), archive + " を解凍中",
                state -> switch (state) {
                case SUCCEEDED -> archive + " を解凍しました";
                case FAILED -> archive + " を解凍できませんでした";
                case CANCELLED -> archive + " の解凍をキャンセルしました";
                default -> null;
                }, () -> {
                    if (plan.openDestination()) {
                        openFavoriteTab(plan.destination());
                    }
                }, error -> {
                }, null);
    }

    /** Binds a file task to the progress toast, starts it and refreshes the view when it ends. */
    private void startFileTask(Task<?> task, String title) {
        startFileTask(task, title, () -> {
        });
    }

    private void startFileTask(Task<?> task, String title, Runnable onSuccess) {
        startFileTask(task, title, onSuccess, error -> {
        });
    }

    /** Shows the task as a toast and hands a failure to {@code onFailure} once it has ended. */
    private void startFileTask(Task<?> task, String title, Runnable onSuccess, Consumer<Throwable> onFailure) {
        startFileTask(task, title, null, onSuccess, onFailure, null);
    }

    /** Shows the task as a toast and hands a failure to {@code onFailure} once it has ended. */
    private void startFileTask(Task<?> task, String title, Runnable onSuccess, Consumer<Throwable> onFailure,
            Supplier<ARXToast.DetailSnapshot> details) {
        startFileTask(task, title, null, onSuccess, onFailure, details);
    }

    /**
     * Shows the task as a toast and hands a failure to {@code onFailure} once it has ended.
     * {@code finishTitle} may replace the running title with a past-tense sentence when the task
     * reaches a terminal state.
     */
    private void startFileTask(Task<?> task, String title, Function<TaskState, String> finishTitle, Runnable onSuccess,
            Consumer<Throwable> onFailure, Supplier<ARXToast.DetailSnapshot> details) {
        FileTaskProgress progress = new FileTaskProgress(task, title, details);
        fileTasks.add(progress);
        progress.show();
        task.onDone(done -> {
            String finished = finishTitle == null ? null : finishTitle.apply(done.state());
            progress.finish(finished);
            if (done.state() == TaskState.SUCCEEDED) {
                onSuccess.run();
            } else if (done.error() != null) {
                onFailure.accept(done.error());
            }
            refresh();
        });
        VirtualThreadPool.shared().submit(task);
    }

    /** Creates a notice which is dismissed when the file manager stops being visible. */
    private ARXToast fileToast() {
        fileToasts.removeIf(toast -> !toast.isShowing());
        ARXToast toast = new ARXToast(this);
        fileToasts.add(toast);
        return toast;
    }

    /** Removes every notice owned by the file manager, leaving running tasks untouched. */
    private void hideFileToasts() {
        List<ARXToast> open = new ArrayList<>(fileToasts);
        fileToasts.clear();
        for (FileTaskProgress progress : fileTasks) {
            progress.detachToast();
        }
        for (ARXToast toast : open) {
            toast.closeImmediately();
        }
    }

    /** Reattaches progress notices for tasks still running when the file manager returns. */
    private void showRunningFileTasks() {
        if (isShowing()) {
            for (FileTaskProgress progress : List.copyOf(fileTasks)) {
                progress.show();
            }
        }
    }

    /** Shows a notice now, or keeps it until the file manager is visible again. */
    private void fileNotice(Runnable notice) {
        if (isShowing()) {
            notice.run();
        } else {
            pendingFileNotices.add(notice);
        }
    }

    /** Shows notices raised by background work while the file manager was hidden. */
    private void showPendingFileNotices() {
        if (!isShowing() || pendingFileNotices.isEmpty()) {
            return;
        }
        List<Runnable> notices = new ArrayList<>(pendingFileNotices);
        pendingFileNotices.clear();
        notices.forEach(Runnable::run);
    }

    /** The progress notice for one running file task, detachable while another activity is shown. */
    private final class FileTaskProgress {

        private final Task<?> task;

        private final String title;

        private final Supplier<ARXToast.DetailSnapshot> details;

        private ARXToast toast;

        FileTaskProgress(Task<?> task, String title, Supplier<ARXToast.DetailSnapshot> details) {
            this.task = task;
            this.title = title;
            this.details = details;
        }

        void show() {
            if (toast == null && !task.isDone() && isShowing()) {
                toast = fileToast();
                toast.showDetails(task, title, details == null ? null : details::get);
            }
        }

        void detachToast() {
            toast = null;
        }

        void finish(String finishedTitle) {
            fileTasks.remove(this);
            if (toast != null) {
                if (finishedTitle != null) {
                    toast.updateProgressTitle(finishedTitle);
                }
                toast = null;
            }
        }
    }

    public void refresh() {
        refresh(null);
    }

    /** Enables or disables folder watching when the host has no native showing state. */
    void monitorChanges(boolean active) {
        monitoringChanges = active;
        updateFolderWatch();
    }

    /** Only the active real folder is watched, even when the file manager is detached. */
    private void updateFolderWatch() {
        Path path = (isShowing() || monitoringChanges) && lastTabLocation != null ? lastTabLocation.path() : null;
        Path folder = path != null && path.getFileSystem().equals(FileSystems.getDefault()) ? path : null;
        if (Objects.equals(folder, watchedFolder)) {
            return;
        }
        folderRefresh.stop();
        if (folderWatcher != null) {
            folderWatcher.interrupt();
            folderWatcher = null;
        }
        watchedFolder = folder;
        if (folder != null) {
            folderWatcher = Thread.ofVirtual().name("danaan-file-watch").unstarted(() -> watchFolder(folder));
            folderWatcher.start();
        }
    }

    private void watchFolder(Path path) {
        Thread watcher = Thread.currentThread();
        try (WatchService service = path.getFileSystem().newWatchService()) {
            path.register(service, ENTRY_CREATE, ENTRY_DELETE, ENTRY_MODIFY);
            // Reconcile changes made before registration, including while the file manager was hidden.
            scheduleFolderRefresh(watcher);
            while (!watcher.isInterrupted()) {
                WatchKey key = service.take();
                key.pollEvents();
                scheduleFolderRefresh(watcher);
                if (!key.reset()) {
                    return;
                }
            }
        } catch (IOException | UnsupportedOperationException ignored) {
            // An archive file, removed folder or unsupported volume can still be listed manually.
        } catch (InterruptedException stopped) {
            watcher.interrupt();
        }
    }

    private void scheduleFolderRefresh(Thread watcher) {
        if (!folderRefreshPending.compareAndSet(false, true)) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            folderRefreshPending.set(false);
            if (folderWatcher == watcher) {
                // Waiting for a quiet moment merges a burst of files into one listing instead of
                // rebuilding a huge folder after every individual file arrives.
                folderRefresh.restart();
            }
        });
    }

    private void refresh(String selection) {
        // The old listing is still on screen here, so this is the last chance to remember it.
        if (lastTab != null && lastTabLocation != null) {
            viewStates.put(viewStateKey(lastTab, lastTabLocation), captureViewState());
        }
        FileTab active = tabs.active();
        homeReady = false;
        long id = ++request;
        listingInProgress = active != null;
        if (active == null) {
            entries.clear();
            folderEmpty = false;
            tableModel.fireTableDataChanged();
            updateViews();
            showPath("フォルダを追加してください");
            status.setText("");
            capacity.setText("");
            updateViewport();
            return;
        }
        FileLocation location = active.current();
        long started = System.nanoTime();
        if (location instanceof FileLocation.Home) {
            showPath("HOME");
            status.setText("読み込み中...");
            capacity.setText("");
            // Leave the previous view and the previous entries in place until the listing is
            // complete. The home panel is then built once with the real drive cards instead of
            // appearing first with an empty drive section and laying out again when they arrive.
            browser.listHome((found, error) -> {
                if (id != request) {
                    return;
                }
                listingInProgress = false;
                entries.clear();
                if (found != null) {
                    entries.addAll(found);
                }
                tableModel.fireTableDataChanged();
                updateViews();
                buildHome();
                homeReady = true;
                updateViewport();
                status.setText(entries.size() + " 箇所" + elapsed(started) + (error == null ? "" : "  ·  読み込みに失敗しました"));
                restoreViewState(active, location, null, id);
            });
            return;
        }
        updateViewport();
        Path path = ((FileLocation.Folder) location).path();
        showPath(FileBrowser.displayPath(path));
        browser.list(path, (found, error) -> {
            if (id != request) {
                return;
            }
            listingInProgress = false;
            entries.clear();
            if (found != null) {
                entries.addAll(found);
            }
            tableModel.fireTableDataChanged();
            updateViews();
            if (selection != null) {
                selectPreviousFolder(selection);
            }
            long bytes = 0;
            largestListedFile = 0;
            for (FileBrowser.Entry entry : entries) {
                bytes += entry.size();
                if (!entry.directory()) {
                    largestListedFile = Math.max(largestListedFile, entry.size());
                }
            }
            table.fitColumns(largestListedFile);
            folderEmpty = entries.isEmpty();
            updateViewport();
            status.setText(String.format(Locale.ROOT, "%1$d 項目  ·  %2$s", entries.size(), humanSize(bytes))
                    + (searchWords.isEmpty() ? "" : String.format(Locale.ROOT, "  ·  %1$d 件一致", visibleEntries().size()))
                    + elapsed(started)
                    + (error == null ? "" : "  ·  読み込みに失敗しました"));
            capacity.setText(driveCapacity(location));
            restoreViewState(active, location, selection, id);
        });
    }

    private static String viewStateKey(FileTab tab, FileLocation location) {
        return tab.id() + "\t" + location.key();
    }

    private ViewState captureViewState() {
        return new ViewState(new Point(listScroll.getViewport().getViewPosition()), selectedPaths(), leadSelectionIndex());
    }

    /** Reapplies the remembered offset once the new listing has laid out, unless it is stale. */
    private void restoreViewState(FileTab tab, FileLocation location, String selection, long id) {
        ViewState state = viewStates.get(viewStateKey(tab, location));
        SwingUtilities.invokeLater(() -> {
            if (id != request) {
                return;
            }
            JViewport viewport = listScroll.getViewport();
            boolean home = location instanceof FileLocation.Home;
            if (state == null) {
                // A location seen for the first time starts at the top, not at the previous one,
                // with its first entry focused just like an ordinary folder.
                viewport.setViewPosition(new Point(0, 0));
                if (!home) {
                    selectVisibleIndex(0);
                }
            } else {
                boolean restored = restoreSelection(state.selection());
                if (!restored && !home && state.leadIndex() >= 0) {
                    // The focused entry is gone (deleted, or reopened under a different virtual
                    // file system inside an archive): focus the entry which slid into its place,
                    // or the previous one when it was the last entry.
                    selectVisibleIndex(state.leadIndex());
                }
                viewport.setViewPosition(new Point(state.scroll()));
            }
            if (selection != null) {
                selectPreviousFolder(selection);
            }
        });
    }

    private void selectPreviousFolder(String selection) {
        // An archive may have been reopened in a different virtual file system.
        for (FileBrowser.Entry entry : entries) {
            if (selection.equals(FileBrowser.displayPath(entry.path()))) {
                restoreSelection(List.of(entry.path()));
                if (view == View.DETAILS) {
                    Rectangle row = table.getCellRect(table.getSelectedRow(), 0, true);
                    if (!table.getVisibleRect().contains(row)) {
                        table.scrollRectToVisible(row);
                    }
                } else {
                    JList<FileBrowser.Entry> list = activeList();
                    Rectangle row = list.getCellBounds(list.getSelectedIndex(), list.getSelectedIndex());
                    if (row != null && !list.getVisibleRect().contains(row)) {
                        list.ensureIndexIsVisible(list.getSelectedIndex());
                    }
                }
                return;
            }
        }
    }

    /** The virtual home: collapsible drive and network sections, styled like Files. */
    private JPanel homePane() {
        homeContent = new HomeContent();
        // The panel is the scroll view itself. A nested scroll pane would swallow the wheel: the
        // Swing wheel handler consumes the event even when its own bars are not visible.
        return homeContent;
    }

    private void buildHome() {
        if (homeContent == null) {
            return;
        }
        homeContent.removeAll();
        addHomeSection("ドライブ", "ドライブ", Icons.of("iconoir:hard-drive", 16, Theme.MUTED));
        gap();
        addHomeSection("ネットワーク", "ネットワーク", Icons.of("mdi:lan", 16, Theme.MUTED));
        gap();
        addFavoriteSection();
        if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows")) {
            gap();
            addPinnedSection();
            gap();
            addSystemSection();
        }
        homeContent.add(Box.createVerticalGlue(), "pushy, growy");
        homeContent.revalidate();
        homeContent.repaint();
    }

    /** Folders the user added from a tab's context menu. */
    private void addFavoriteSection() {
        JPanel header = new ARXFlexPanel().gap(6).padding(4, 0, 4, 6);
        header.setOpaque(false);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        JLabel label = new ARXLabel("お気に入り");
        label.setFont(Theme.font(Font.BOLD, 13));
        label.setForeground(Theme.TEXT);
        header.add(new ARXLabel(Icons.of("mdi:star", 16, Theme.MUTED)));
        header.add(label);
        homeContent.add(header);

        JPanel items = new WrapPanel();
        items.setBackground(Theme.BACKGROUND);
        items.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 18, 6, 0));
        List<Path> favorites = FavoriteFolders.folders();
        if (favorites.isEmpty()) {
            JLabel empty = new ARXLabel("お気に入りフォルダはありません");
            empty.setFont(FileListSettings.get().listFont());
            empty.setForeground(Theme.MUTED);
            items.add(empty);
        }
        for (Path folder : favorites) {
            String name = folder.getFileName() == null ? folder.toString() : folder.getFileName().toString();
            FileBrowser.Entry probe = new FileBrowser.Entry(folder, name, Files.isDirectory(folder), PathUtil.isArchive(folder), 0, 0, "");
            int favoriteSlot = FavoriteFolders.shortcut(folder);
            String shortcut = favoriteSlot < 0 ? null : PRESENTATION.primaryShortcutText(favoriteSlotAction(favoriteSlot));
            String favoriteAlias = FavoriteFolders.alias(folder);
            JPanel card = favoriteTile(name, iconFor(probe, 20), () -> openPath(folder), shortcut, favoriteAlias);
            if (!favoriteAlias.isBlank()) {
                card.setToolTipText(Translations.text("Alias: {0}", favoriteAlias) + "  ·  " + folder);
            }
            Path target = folder;
            card.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent event) {
                    if (event.isPopupTrigger()) {
                        showFavoriteMenu(event, target);
                    }
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    if (event.isPopupTrigger()) {
                        showFavoriteMenu(event, target);
                    }
                }
            });
            items.add(card);
        }
        homeContent.add(items, "growx, wmin 0");
    }

    private void showFavoriteMenu(MouseEvent event, Path folder) {
        int assigned = FavoriteFolders.shortcut(folder);
        JPopupMenu menu = ARXContextMenu.of(m -> {
            m.menu(I.translate("Shortcut keys"), sub -> {
                for (int key = 0; key <= 9; key++) {
                    int digit = key;
                    String shortcut = PRESENTATION.shortcutText(favoriteSlotAction(key));
                    sub.radio(I.translate("Slot {0}", key))
                            .shortcut(shortcut.isEmpty() ? Translations.text("No shortcut assigned") : shortcut)
                            .selected(assigned == key)
                            .action(() -> {
                                FavoriteFolders.shortcut(folder, digit);
                                buildHome();
                            });
                }
                sub.radio(I.translate("None")).selected(assigned < 0).action(() -> {
                    FavoriteFolders.shortcut(folder, -1);
                    buildHome();
                });
            });
            m.menu(I.translate("Set alias…"), Icons.pencil()).action(() -> editFavoriteAlias(folder));
            m.separator();
            m.menu(I.translate("Remove from favorites")).action(() -> {
                FavoriteFolders.remove(folder);
                buildHome();
            });
        });
        menu.show(event.getComponent(), event.getX(), event.getY());
    }

    /** Lets the user set a word which opens this favourite from the launcher search. */
    private void editFavoriteAlias(Path folder) {
        FavoriteAliasDialog.show(this, folder, FavoriteFolders.alias(folder), alias -> {
            FavoriteFolders.alias(folder, alias);
            buildHome();
        });
    }

    private static ActionId favoriteSlotAction(int slot) {
        return ActionId.valueOf("FILE_OPEN_FAVORITE_" + slot);
    }

    /** Standard shell folders, with the localized Japanese name as a fallback. */
    private void addPinnedSection() {
        JPanel header = new ARXFlexPanel().gap(6).padding(4, 0, 4, 6);
        header.setOpaque(false);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        JLabel label = new ARXLabel("システムフォルダ");
        label.setFont(Theme.font(Font.BOLD, 13));
        label.setForeground(Theme.TEXT);
        header.add(new ARXLabel(Icons.folder(16, Theme.MUTED)));
        header.add(label);
        homeContent.add(header);

        JPanel items = new WrapPanel();
        items.setBackground(Theme.BACKGROUND);
        items.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 18, 6, 0));
        items.add(pinnedTile("デスクトップ", "Desktop", "デスクトップ", "mdi:monitor"));
        items.add(pinnedTile("ダウンロード", "Downloads", "ダウンロード", "mdi:download"));
        items.add(pinnedTile("ドキュメント", "Documents", "ドキュメント", "mdi:file-document"));
        items.add(pinnedTile("ピクチャ", "Pictures", "ピクチャ", "mdi:image"));
        items.add(pinnedTile("ミュージック", "Music", "ミュージック", "mdi:music"));
        items.add(pinnedTile("ビデオ", "Videos", "ビデオ", "mdi:video"));
        items.add(linkTile("ゴミ箱", Icons.trash(20, Theme.MUTED), () -> launch(new String[] {"explorer.exe", "shell:RecycleBinFolder"})));
        homeContent.add(items, "growx, wmin 0");
    }

    private JPanel pinnedTile(String name, String english, String japanese, String icon) {
        Path home = Path.of(System.getProperty("user.home"));
        Path folder = home.resolve(english);
        if (!Files.isDirectory(folder)) {
            Path localized = home.resolve(japanese);
            if (Files.isDirectory(localized)) {
                folder = localized;
            }
        }
        Path target = folder;
        return linkTile(name, Icons.of(icon, 20, Theme.MUTED), () -> tabs.navigate(target));
    }

    /** Well-known Windows entry points, launched through the shell rather than as file paths. */
    private record SystemLink(String name, String[] command, Icon icon) {
    }

    private void addSystemSection() {
        JPanel header = new ARXFlexPanel().gap(6).padding(4, 0, 4, 6);
        header.setOpaque(false);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        JLabel label = new ARXLabel("システムツール");
        label.setFont(Theme.font(Font.BOLD, 13));
        label.setForeground(Theme.TEXT);
        header.add(new ARXLabel(Icons.settings(16, Theme.MUTED)));
        header.add(label);
        homeContent.add(header);

        JPanel items = new WrapPanel();
        items.setBackground(Theme.BACKGROUND);
        items.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 18, 6, 0));
        List<SystemLink> links = List.of(new SystemLink("エクスプローラー", new String[] {"explorer.exe"}, Icons
                .folder(20, Theme.MUTED)), new SystemLink("設定", new String[] {"ms-settings:"}, Icons
                        .settings(20, Theme.MUTED)), new SystemLink("Windows ツール", new String[] {"explorer.exe",
                                "shell:Common Administrative Tools"}, Icons
                                        .settings(20, Theme.MUTED)), new SystemLink("タスク スケジューラ", new String[] {"taskschd.msc"}, Icons
                                                .clock(20, Theme.MUTED)), new SystemLink("Windows セキュリティ", new String[] {
                                                        "windowsdefender:"}, Icons
                                                                .check(20, Theme.MUTED)), new SystemLink("リモート デスクトップ接続", new String[] {
                                                                        "mstsc.exe"}, Icons
                                                                                .of("mdi:export", 20, Theme.MUTED)), new SystemLink("Windows Update", new String[] {
                                                                                        "ms-settings:windowsupdate"}, Icons
                                                                                        .refresh(20, Theme.MUTED)));
        links = new ArrayList<>(links);
        links.add(new SystemLink("画面を削減", WindowsDisplayMode.EXTERNAL.command(),
                Icons.of("mdi:monitor", 20, Theme.MUTED)));
        links.add(new SystemLink("画面を拡張", WindowsDisplayMode.EXTEND.command(),
                Icons.of("mdi:monitor-multiple", 20, Theme.MUTED)));
        for (SystemLink link : links) {
            items.add(linkTile(link.name(), link.icon(), () -> launch(link.command())));
        }
        homeContent.add(items, "growx, wmin 0");
    }

    private JPanel linkTile(String name, Icon icon, Runnable action) {
        return linkTile(name, icon, action, null);
    }

    /** A favourite tile which also shows the launcher alias when one is set. */
    private JPanel favoriteTile(String name, Icon icon, Runnable action, String hint, String alias) {
        if (alias == null || alias.isBlank()) {
            return linkTile(name, icon, action, hint);
        }
        JPanel tile = new CardPanel(new MigLayout("insets 4 8 4 8, gap 6, aligny center, hideMode 3"));
        Dimension size = new Dimension(CARD_WIDTH, CARD_HEIGHT);
        tile.setPreferredSize(size);
        tile.setMinimumSize(size);
        tile.setMaximumSize(size);
        JLabel label = new ARXLabel(truncate(name, 24));
        label.setFont(Theme.font(Font.PLAIN, 12));
        label.setForeground(Theme.TEXT);
        JLabel aliasLabel = new ARXLabel(truncate(alias, 22));
        aliasLabel.setFont(Theme.font(Font.PLAIN, 10));
        aliasLabel.setForeground(Theme.MUTED);
        ARXFlexPanel texts = new ARXFlexPanel().vertical().gap(0);
        texts.add(label);
        texts.add(aliasLabel);
        tile.add(new ARXLabel(icon));
        tile.add(texts, "growx, pushx, wmin 0");
        if (hint != null) {
            JLabel key = new ARXLabel(hint);
            key.setFont(Theme.font(Font.BOLD, 11));
            key.setForeground(Theme.MUTED);
            tile.add(key);
        }
        onActivate(tile, action);
        return tile;
    }

    private JPanel linkTile(String name, Icon icon, Runnable action, String hint) {
        JPanel tile = new CardPanel(new MigLayout("insets 5 8 5 8, gap 6, aligny center, hideMode 3"));
        Dimension size = new Dimension(CARD_WIDTH, CARD_HEIGHT);
        tile.setPreferredSize(size);
        tile.setMinimumSize(size);
        tile.setMaximumSize(size);
        JLabel label = new ARXLabel(truncate(name, 24));
        label.setFont(Theme.font(Font.PLAIN, 12));
        label.setForeground(Theme.TEXT);
        tile.add(new ARXLabel(icon));
        tile.add(label, "growx, pushx, wmin 0");
        if (hint != null) {
            JLabel key = new ARXLabel(hint);
            key.setFont(Theme.font(Font.BOLD, 11));
            key.setForeground(Theme.MUTED);
            tile.add(key);
        }
        onActivate(tile, action);
        return tile;
    }

    private static void onActivate(JPanel tile, Runnable action) {
        tile.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent event) {
                if (event.getButton() == MouseEvent.BUTTON1 && !event.isPopupTrigger()
                        && event.getClickCount() == FileSettings.openClickCount()) {
                    action.run();
                }
            }
        });
    }

    private void launch(String[] command) {
        List<String> arguments = new ArrayList<>();
        arguments.add("cmd");
        arguments.add("/c");
        arguments.add("start");
        arguments.add("");
        arguments.addAll(List.of(command));
        try {
            new ProcessBuilder(arguments).start();
        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "起動できませんでした: " + e.getMessage(), "システム", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void gap() {
        homeContent.add(Box.createVerticalStrut(12));
    }

    private void addHomeSection(String title, String section, Icon icon) {
        JPanel header = new ARXFlexPanel().gap(6).padding(4, 0, 4, 6);
        header.setOpaque(false);
        header.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        JLabel label = new ARXLabel(title);
        label.setFont(Theme.font(Font.BOLD, 13));
        label.setForeground(Theme.TEXT);
        header.add(new ARXLabel(icon));
        header.add(label);
        homeContent.add(header);

        JPanel items = new WrapPanel();
        items.setBackground(Theme.BACKGROUND);
        items.setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 18, 6, 0));
        List<FileBrowser.Entry> found = entries.stream().filter(entry -> section.equals(entry.section())).toList();
        if (found.isEmpty()) {
            JLabel empty = new ARXLabel(section.equals("ネットワーク") ? "ネットワークの場所はありませんでした" : "ドライブはありませんでした");
            empty.setFont(FileListSettings.get().listFont());
            empty.setForeground(Theme.MUTED);
            items.add(empty);
        }
        for (FileBrowser.Entry entry : found) {
            items.add(homeTile(entry));
        }
        homeContent.add(items, "growx, wmin 0");
    }

    private JPanel homeTile(FileBrowser.Entry entry) {
        JPanel tile = new CardPanel(new MigLayout("insets 5 8 5 8, gap 6, aligny center, hideMode 3"));
        Dimension size = new Dimension(CARD_WIDTH, CARD_HEIGHT);
        tile.setPreferredSize(size);
        tile.setMinimumSize(size);
        tile.setMaximumSize(size);
        boolean network = "ネットワーク".equals(entry.section());
        Icon cardIcon = network ? nativeIcon(entry) : Icons.of("iconoir:hard-drive", 20, Theme.MUTED);
        JLabel icon = new ARXLabel(cardIcon != null ? cardIcon : glyphIcon(network, 20));
        tile.add(icon);
        JPanel text = new ARXFlexPanel().vertical().gap(0);
        JLabel name = new ARXLabel(truncate(entry.name(), 24));
        name.setFont(Theme.font(Font.PLAIN, 12));
        name.setForeground(Theme.TEXT);
        name.setAlignmentX(Component.LEFT_ALIGNMENT);
        text.add(name);
        if (entry.total() > 0) {
            text.add(Box.createVerticalStrut(2));
            // The number is the free share, but the warning thresholds describe how full the drive
            // is: 70% used is worth a second look, 90% is urgent.
            int percent = (int) Math.round(entry.free() * 100.0 / entry.total());
            int used = 100 - percent;
            Font detailFont = Theme.font(Font.PLAIN, Math.max(8, FileListSettings.get().fileListFontSize.get() - 2));
            JPanel detail = new ARXFlexPanel().gap(0);
            detail.setAlignmentX(Component.LEFT_ALIGNMENT);
            JLabel sizes = new ARXLabel("残り " + humanSize(entry.free()) + " / " + humanSize(entry.total()) + " ");
            sizes.setFont(detailFont);
            sizes.setForeground(Theme.MUTED);
            JLabel ratio = new ARXLabel("(" + percent + "%)");
            ratio.setFont(detailFont);
            ratio.setForeground(used >= 90 ? Theme.DANGER : used >= 70 ? Theme.GOLD : Theme.MUTED);
            detail.add(sizes);
            detail.add(ratio);
            text.add(detail);

            JProgressBar usage = new JProgressBar(0, 100);
            usage.setValue(used);
            usage.setStringPainted(false);
            usage.setBorderPainted(false);
            usage.setBackground(Theme.BACKGROUND);
            usage.setForeground(used >= 90 ? Theme.DANGER : used >= 70 ? Theme.GOLD : Theme.ACCENT);
            usage.setPreferredSize(new Dimension(0, UIScale.scale(4)));
            text.add(Box.createVerticalStrut(3));
            text.add(usage, "growx, wmin 0");
        }
        tile.add(text, "growx, pushx, wmin 0");
        onActivate(tile, () -> {
            if (entry.path() != null) {
                tabs.navigate(entry.path());
            }
        });
        return tile;
    }

    /** Uses the shell's own drive/network icon when the platform provides one. */
    private static Icon nativeIcon(FileBrowser.Entry entry) {
        if (entry.path() == null) {
            return null;
        }
        try {
            return FileSystemView.getFileSystemView().getSystemIcon(entry.path().toFile(), 20, 20);
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    /** Deterministic fallback which is deliberately not a folder glyph. */
    private static Icon glyphIcon(boolean network, int size) {
        return new Icon() {
            @Override
            public int getIconWidth() {
                return size;
            }

            @Override
            public int getIconHeight() {
                return size;
            }

            @Override
            public void paintIcon(Component component, Graphics graphics, int x, int y) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setColor(Theme.MUTED);
                    if (network) {
                        g.fillOval(x + 1, y + 6, 7, 7);
                        g.fillOval(x + size - 8, y + 6, 7, 7);
                        g.drawLine(x + 6, y + 9, x + size - 8, y + 9);
                    } else {
                        g.fillRoundRect(x + 1, y + 5, size - 2, size - 9, 3, 3);
                        g.fillRect(x + 3, y + 7, size - 8, 2);
                        g.setColor(Theme.ACCENT);
                        g.fillOval(x + size - 5, y + 9, 2, 2);
                    }
                } finally {
                    g.dispose();
                }
            }
        };
    }

    private static String truncate(String text, int limit) {
        return text.length() <= limit ? text : text.substring(0, limit) + "…";
    }

    /** Rounded home card with a subtle highlight while the pointer is over it. */
    private static final class CardPanel extends JPanel {

        private boolean hover;

        CardPanel(LayoutManager layout) {
            super(layout);
            setOpaque(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent event) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    hover = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g = (Graphics2D) graphics.create();
            try {
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(hover ? Theme.ACCENT_SOFT : Theme.SURFACE);
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 6, 6);
            } finally {
                g.dispose();
            }
            super.paintComponent(graphics);
        }
    }

    /** Follows the viewport width so the home page never needs a horizontal scrollbar. */
    private static final class HomeContent extends JPanel implements Scrollable {

        HomeContent() {
            setLayout(new MigLayout("insets 12 18 16 18, flowy, fillx, gap 0, hideMode 3", "[fill, grow]"));
            setBackground(Theme.BACKGROUND);
            Ime.disable(this);
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override
                public void focusGained(java.awt.event.FocusEvent event) {
                    Ime.disable(HomeContent.this);
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            Dimension size = super.getPreferredSize();
            return new Dimension(0, size.height);
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(24, visible.height - 24);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    /**
     * Wraps fixed-size home cards into as many rows as the current viewport width allows. MigLayout
     * gives this panel the full column width only when it is added with {@code growx}, otherwise
     * FlowLayout sees a panel as wide as all cards combined and never wraps them.
     */
    private static final class WrapPanel extends JPanel {

        private int lastWidth = -1;

        WrapPanel() {
            super(new FlowLayout(FlowLayout.LEFT, CARD_GAP_X, CARD_GAP_Y));
            // FlowLayout wraps immediately, but the panel's height is derived from the width it got
            // in the previous pass. Ask the parent to lay out again once a resize changes that width.
            addComponentListener(new ComponentAdapter() {
                @Override
                public void componentResized(ComponentEvent event) {
                    if (getWidth() != lastWidth) {
                        lastWidth = getWidth();
                        Container parent = getParent();
                        if (parent != null) {
                            parent.revalidate();
                        }
                    }
                }
            });
        }

        @Override
        public Dimension getPreferredSize() {
            int width = availableWidth();
            int left = getInsets().left;
            int right = getInsets().right;
            // FlowLayout starts each row at the left inset and measures against a maximum that has
            // already had both insets removed, so the left inset counts twice.
            int columns = Math.max(1, (width + CARD_GAP_X - 2 * left - right) / (CARD_WIDTH + CARD_GAP_X));
            int rows = (getComponentCount() + columns - 1) / columns;
            int height = rows * (CARD_HEIGHT + CARD_GAP_Y) + getInsets().top + getInsets().bottom;
            return new Dimension(0, Math.max(height, 24));
        }

        private int availableWidth() {
            Container parent = getParent();
            if (parent != null && parent.getParent() instanceof JViewport viewport && viewport.getWidth() > 0) {
                return viewport.getWidth() - HOME_INSET_X;
            }
            if (getWidth() > 0) {
                return getWidth();
            }
            return parent != null && parent.getWidth() > 0 ? parent.getWidth() - HOME_INSET_X : 4 * (CARD_WIDTH + CARD_GAP_X);
        }
    }

    private static String elapsed(long started) {
        return "  ·  " + (System.nanoTime() - started) / 1_000_000 + " ms";
    }

    /** A centered hint shown when the open folder has no entries. */
    private static final class EmptyFolderPane extends ARXPanel implements Scrollable {

        EmptyFolderPane() {
            super(new java.awt.GridBagLayout());
            setOpaque(true);
            setBackground(Theme.BACKGROUND);

            java.awt.GridBagConstraints constraints = new java.awt.GridBagConstraints();
            constraints.gridx = 0;
            constraints.gridy = 0;
            constraints.anchor = java.awt.GridBagConstraints.CENTER;
            constraints.insets = new java.awt.Insets(0, 0, 6, 0);

            ARXLabel glyph = new ARXLabel(Icons.folder(34, Theme.FAINT));
            add(glyph, constraints);
            constraints.gridy = 1;
            add(new ARXLabel("このフォルダは空です").font(Theme.font(Font.BOLD, 14)).color(Theme.TEXT), constraints);
            constraints.gridy = 2;
            add(new ARXLabel("ファイルをドロップするか、右クリックで新規作成できます").font(Theme.font(Font.PLAIN, 12))
                    .color(Theme.MUTED), constraints);
            // A panel does not take keyboard focus on a click by itself, unlike the file lists.
            setFocusable(true);
            MouseAdapter focusOnPress = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent event) {
                    requestFocusInWindow();
                }
            };
            addMouseListener(focusOnPress);
            for (Component child : getComponents()) {
                child.addMouseListener(focusOnPress);
            }
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return true;
        }

        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 24;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(24, visible.height);
        }
    }

    private static String humanSize(long bytes) {
        return SizeFormat.format(bytes);
    }

    private static ARXWrapLabel note(String text) {
        ARXWrapLabel label = new ARXWrapLabel().font(Theme.font(Font.PLAIN, 12)).color(Theme.MUTED);
        label.setSource(text);
        return label;
    }

    /** Shows the path at a fixed width so a long folder name cannot push the status bar out of view. */
    private void showPath(String text) {
        fullPath = text == null ? "" : text;
        pathLabel.setToolTipText(fullPath);
        int available = Math.max(20, pathLabel.getPreferredSize().width - 8);
        FontMetrics metrics = pathLabel.getFontMetrics(pathLabel.getFont());
        String shown = fullPath;
        if (metrics.stringWidth(shown) > available) {
            while (!shown.isEmpty() && metrics.stringWidth(shown + "…") > available) {
                shown = shown.substring(0, shown.length() - 1);
            }
            shown += "…";
        }
        pathLabel.setText(shown);
    }

    /** Adds the free and total space of the drive holding the current folder to the status line. */
    private static String driveCapacity(FileLocation location) {
        Path path = location == null ? null : location.path();
        if (path == null) {
            return "";
        }
        try {
            File folder = path.toFile();
            long total = folder.getTotalSpace();
            if (total <= 0) {
                return "";
            }
            return "ドライブ 残り " + humanSize(folder.getUsableSpace()) + " / " + humanSize(total);
        } catch (RuntimeException ignored) {
            return "";
        }
    }

    private static String date(long millis) {
        if (millis <= 0) {
            return "";
        }
        return DATE.format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()));
    }

    private void clearFileHover() {
        table.hover.clear();
        contentList.hover.clear();
        tileList.hover.clear();
    }

    /** Tracks the pointed-at item and repaints only the old and new item bounds. */
    private static final class FileItemHover extends MouseAdapter {
        private final JComponent view;
        private final ToIntFunction<Point> indexAt;
        private final IntFunction<Rectangle> itemBounds;
        private int index = -1;

        FileItemHover(JComponent view, ToIntFunction<Point> indexAt, IntFunction<Rectangle> itemBounds) {
            this.view = view;
            this.indexAt = indexAt;
            this.itemBounds = itemBounds;
            view.addMouseListener(this);
            view.addMouseMotionListener(this);
        }

        @Override
        public void mouseEntered(MouseEvent event) {
            mouseMoved(event);
        }

        @Override
        public void mouseMoved(MouseEvent event) {
            setIndex(indexAt.applyAsInt(event.getPoint()));
        }

        @Override
        public void mouseExited(MouseEvent event) {
            clear();
        }

        @Override
        public void mouseDragged(MouseEvent event) {
            clear();
        }

        void clear() {
            setIndex(-1);
        }

        boolean isOver(int item) {
            return item >= 0 && item == index;
        }

        private void setIndex(int next) {
            if (index != next) {
                int previous = index;
                index = next;
                repaint(previous);
                repaint(next);
            }
        }

        private void repaint(int item) {
            if (item >= 0) {
                Rectangle bounds = itemBounds.apply(item);
                if (bounds != null) {
                    view.repaint(bounds);
                }
            }
        }
    }

    /** Starts a file drag before the selection gesture can extend the selected rows. */
    static final class FileList extends ARXList<FileBrowser.Entry> {

        private final FileItemHover hover = new FileItemHover(this, this::itemAt, index -> getCellBounds(index, index));

        private FileDragStart dragStart;

        FileList(ListModel<FileBrowser.Entry> model) {
            super(model);
            // The list only takes keyboard navigation, so a Japanese IME must never intercept keys.
            Ime.disable(this);
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override
                public void focusGained(java.awt.event.FocusEvent event) {
                    Ime.disable(FileList.this);
                }
            });
        }

        void dragStart(FileDragStart start) {
            dragStart = start;
        }

        boolean containsItem(Point point) {
            return itemAt(point) >= 0;
        }

        private int itemAt(Point point) {
            int index = locationToIndex(point);
            return index >= 0 && getCellBounds(index, index).contains(point) ? index : -1;
        }

        @Override
        protected void processMouseMotionEvent(MouseEvent event) {
            if (dragStart != null && dragStart.dragged(event)) {
                hover.clear();
                return;
            }
            super.processMouseMotionEvent(event);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            JList.DropLocation location = getDropLocation();
            if (location != null) {
                FileDropPaint.highlight((Graphics2D) graphics,
                        getCellBounds(location.getIndex(), location.getIndex()));
            }
        }
    }

    /** Only the file name grows with the viewport; the other columns fit their contents. */
    static final class FileTable extends ARXTable {

        /** Gap between the right-aligned size text and the modified date column. */
        private static final int SIZE_TRAILING_GAP = 58;

        /** Space kept after the modified date before the table's right edge. */
        private static final int DATE_TRAILING_MARGIN = 39;

        private final FileItemHover hover = new FileItemHover(this, this::rowAtPoint, this::rowBounds);

        private FileDragStart dragStart;

        FileTable(TableModel model) {
            super(model);
            setTableHeader(null);
            // The table only takes keyboard navigation, so a Japanese IME must never intercept keys.
            Ime.disable(this);
            addFocusListener(new java.awt.event.FocusAdapter() {
                @Override
                public void focusGained(java.awt.event.FocusEvent event) {
                    Ime.disable(FileTable.this);
                }
            });
            setAutoResizeMode(AUTO_RESIZE_ALL_COLUMNS);
            FileNameRenderer name = new FileNameRenderer();
            SizeCellRenderer size = new SizeCellRenderer();
            DateCellRenderer date = new DateCellRenderer();
            getColumnModel().getColumn(0).setCellRenderer(new IconRenderer());
            getColumnModel().getColumn(1).setCellRenderer(name);
            getColumnModel().getColumn(2).setCellRenderer(size);
            getColumnModel().getColumn(3).setCellRenderer(date);
        }

        void dragStart(FileDragStart start) {
            dragStart = start;
        }

        @Override
        protected void processMouseMotionEvent(MouseEvent event) {
            if (dragStart != null && dragStart.dragged(event)) {
                hover.clear();
                return;
            }
            super.processMouseMotionEvent(event);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            JTable.DropLocation location = getDropLocation();
            if (location != null && location.getRow() >= 0) {
                FileDropPaint.highlight((Graphics2D) graphics, rowBounds(location.getRow()));
            }
        }

        private Rectangle rowBounds(int row) {
            Rectangle bounds = getCellRect(row, 0, false);
            bounds.x = 0;
            bounds.width = getWidth();
            return bounds;
        }

        void fitColumns(long largestFile) {
            FontMetrics metrics = getFontMetrics(getFont());
            char widestDigit = '0';
            for (char digit = '1'; digit <= '9'; digit++) {
                if (metrics.charWidth(digit) > metrics.charWidth(widestDigit)) {
                    widestDigit = digit;
                }
            }
            fixWidth(column(0), UIScale.scale(26));
            // Cover every size unit, with stable widths in typical folders and room for sizes over 1 TB.
            fitTextColumn(2, widestDigit, UIScale.scale(SIZE_TRAILING_GAP), humanSize(1023),
                    humanSize((1L << 20) - 1), humanSize((1L << 30) - 1),
                    humanSize(Math.max((1L << 40) - 1, largestFile)));
            fitTextColumn(3, widestDigit, UIScale.scale(DATE_TRAILING_MARGIN), DATE_WIDTH_SAMPLE);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            // At very large font sizes, allow scrolling rather than cutting off the fixed columns.
            return super.getScrollableTracksViewportWidth()
                    && (!(getParent() instanceof JViewport viewport) || getMinimumSize().width <= viewport.getWidth());
        }

        private TableColumn column(int modelIndex) {
            return getColumnModel().getColumn(convertColumnIndexToView(modelIndex));
        }

        private void fitTextColumn(int modelIndex, char widestDigit, int trailingPadding, String... samples) {
            TableColumn column = column(modelIndex);
            int index = convertColumnIndexToView(modelIndex);
            int width = 0;
            var renderer = getDefaultRenderer(String.class);
            for (String sample : samples) {
                String probe = sample.replaceAll("[0-9]", String.valueOf(widestDigit));
                Component cell = renderer.getTableCellRendererComponent(this, probe, false, false, -1, index);
                width = Math.max(width, cell.getPreferredSize().width);
            }
            fixWidth(column, width + getIntercellSpacing().width + UIScale.scale(8) + trailingPadding);
        }

        private static void fixWidth(TableColumn column, int width) {
            if (width > column.getMaxWidth()) {
                column.setMaxWidth(width);
            }
            column.setMinWidth(width);
            column.setMaxWidth(width);
        }
    }

    private final class FileTableModel extends AbstractTableModel {
        private final String[] columns = {"", "ファイル名", "サイズ", "最終更新日"};

        FileBrowser.Entry entryAt(int row) {
            return entries.get(row);
        }

        @Override
        public int getRowCount() {
            return entries.size();
        }

        @Override
        public int getColumnCount() {
            return columns.length;
        }

        @Override
        public String getColumnName(int column) {
            return columns[column];
        }

        @Override
        public Class<?> getColumnClass(int column) {
            return switch (column) {
            case 0 -> javax.swing.Icon.class;
            // Raw values keep the row sorter numeric instead of comparing formatted text.
            case 2, 3 -> Long.class;
            default -> String.class;
            };
        }

        @Override
        public Object getValueAt(int row, int column) {
            FileBrowser.Entry entry = entries.get(row);
            return switch (column) {
            case 0 -> iconFor(entry, 16);
            case 1 -> entry.name();
            case 2 -> entry.directory() ? null : entry.size();
            case 3 -> entry.modified();
            default -> null;
            };
        }
    }

    private static javax.swing.Icon iconFor(FileBrowser.Entry entry, int size) {
        if (entry.directory()) {
            return Icons.folder(size, Theme.MUTED);
        }
        return FileIcons.icon(entry.path(), size);
    }

    private static Font fileNameFont(Font font) {
        return font.deriveFont(Font.PLAIN, font.getSize2D() + 1);
    }

    /** The configured physical face may lack symbols which Java's logical fonts can draw. */
    private static Font fileNameFont(Font preferred, String name) {
        if (name == null || preferred.canDisplayUpTo(name) < 0) {
            return preferred;
        }
        Font fallback = new Font(Font.DIALOG, preferred.getStyle(), preferred.getSize()).deriveFont(preferred.getSize2D());
        return fallback.canDisplayUpTo(name) < 0 ? fallback : preferred;
    }

    private static Font metadataFont(Font font) {
        return font.deriveFont(Math.max(8f, font.getSize2D() - 2f));
    }

    private static final class FileMetadata extends JPanel {

        private final JLabel size = new ARXLabel();

        private final JLabel modified = new ARXLabel();

        FileMetadata(boolean stacked) {
            setOpaque(false);
            if (stacked) {
                setLayout(new BorderLayout(0, UIScale.scale(2)));
                size.setHorizontalAlignment(SwingConstants.CENTER);
                modified.setHorizontalAlignment(SwingConstants.CENTER);
                add(size, BorderLayout.NORTH);
                add(modified, BorderLayout.CENTER);
            } else {
                setLayout(new MigLayout("insets 0, gap 12 0, hideMode 3"));
                add(size);
                add(modified);
            }
        }

        void show(FileBrowser.Entry entry, Font font, boolean selected) {
            size.setText(entry.directory() ? "" : humanSize(entry.size()));
            modified.setText(date(entry.modified()));
            size.setVisible(!size.getText().isEmpty());
            modified.setVisible(!modified.getText().isEmpty());
            setVisible(size.isVisible() || modified.isVisible());
            size.setForeground(selected ? Theme.TEXT : isRecent(entry) ? Theme.ACCENT : Theme.MUTED);
            modified.setForeground(size.getForeground());
            Font detailFont = metadataFont(font);
            if (isRecent(entry)) {
                detailFont = detailFont.deriveFont(Font.BOLD);
            }
            size.setFont(detailFont);
            modified.setFont(detailFont);
        }
    }

    /** Explorer-style content view: a large icon beside the name and its details. */
    private static final class ContentRenderer extends JPanel implements ListCellRenderer<FileBrowser.Entry> {

        private final JLabel icon = new ARXLabel();

        private final JLabel name = new ARXLabel();

        private final FileMetadata metadata = new FileMetadata(false);

        ContentRenderer() {
            setLayout(new MigLayout("insets 4 12 4 8, gap 12, hideMode 3"));
            JPanel text = new ARXFlexPanel().vertical().gap(0);
            text.add(name);
            text.add(metadata);
            add(icon);
            add(text, "growx, pushx");
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends FileBrowser.Entry> list, FileBrowser.Entry value, int index, boolean selected, boolean focused) {
            icon.setIcon(iconFor(value, 32));
            name.setText(value.name());
            Font font = list.getFont();
            metadata.show(value, font, selected);
            setBackground(fileListBackground(list, index, selected));
            name.setForeground(!selected && isRecent(value) ? Theme.ACCENT : Theme.TEXT);
            Font nameFont = fileNameFont(font).deriveFont(isRecent(value) ? Font.BOLD : font.getStyle());
            name.setFont(fileNameFont(nameFont, value.name()));
            return this;
        }
    }

    /** Explorer-style tiles: a grid of large icons with a short caption. */
    private static final class TileRenderer extends JPanel implements ListCellRenderer<FileBrowser.Entry> {

        private static final int ICON_SIZE = 40;

        private final JLabel icon = new ARXLabel();

        private final JLabel name = new ARXLabel();

        private final FileMetadata metadata = new FileMetadata(true);

        TileRenderer() {
            setLayout(new BorderLayout(0, UIScale.scale(4)));
            setBorder(javax.swing.BorderFactory.createEmptyBorder(UIScale.scale(8), UIScale.scale(6), UIScale.scale(8), UIScale.scale(6)));
            icon.setHorizontalAlignment(SwingConstants.CENTER);
            name.setHorizontalAlignment(SwingConstants.CENTER);
            JPanel caption = new JPanel(new BorderLayout());
            caption.setOpaque(false);
            caption.add(name, BorderLayout.NORTH);
            caption.add(metadata, BorderLayout.CENTER);
            add(icon, BorderLayout.CENTER);
            add(caption, BorderLayout.SOUTH);
        }

        static int cellWidth(JList<?> list, Font font) {
            FontMetrics metrics = list.getFontMetrics(metadataFont(font));
            int textWidth = Math.max(metrics.stringWidth(DATE_WIDTH_SAMPLE), metrics.stringWidth(humanSize(Long.MAX_VALUE)));
            return Math.max(UIScale.scale(132), textWidth + UIScale.scale(20));
        }

        static int cellHeight(JList<?> list, Font font) {
            int nameHeight = list.getFontMetrics(fileNameFont(font)).getHeight();
            int metadataHeight = list.getFontMetrics(metadataFont(font)).getHeight();
            return Math.max(UIScale.scale(104), UIScale.scale(ICON_SIZE + 24) + nameHeight + 2 * metadataHeight);
        }

        @Override
        public Component getListCellRendererComponent(JList<? extends FileBrowser.Entry> list, FileBrowser.Entry value, int index, boolean selected, boolean focused) {
            icon.setIcon(iconFor(value, ICON_SIZE));
            name.setText(value.name());
            Font font = list.getFont();
            metadata.show(value, font, selected);
            setBackground(fileListBackground(list, index, selected));
            name.setForeground(!selected && isRecent(value) ? Theme.ACCENT : Theme.TEXT);
            Font nameFont = fileNameFont(font).deriveFont(isRecent(value) ? Font.BOLD : font.getStyle());
            name.setFont(fileNameFont(nameFont, value.name()));
            return this;
        }
    }

    private static Color fileListBackground(JList<?> list, int index, boolean selected) {
        if (selected) {
            return Theme.SELECTION;
        }
        return list instanceof FileList files && files.hover.isOver(index) ? Theme.HOVER : list.getBackground();
    }

    private static class FileCellRenderer extends DefaultTableCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                boolean focused, int row, int column) {
            setBackground(table instanceof FileTable files && files.hover.isOver(row) ? Theme.HOVER : null);
            return super.getTableCellRendererComponent(table, value, selected, focused, row, column);
        }
    }

    /** Formats the row sorter's raw byte count; directories keep their size cell blank. */
    private static final class SizeCellRenderer extends RecentCellRenderer {
        SizeCellRenderer() {
            setHorizontalAlignment(SwingConstants.RIGHT);
        }

        @Override
        public Component getTableCellRendererComponent(javax.swing.JTable table, Object value, boolean selected,
                boolean focused, int row, int column) {
            Component component = super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 0, UIScale.scale(FileTable.SIZE_TRAILING_GAP)));
            return component;
        }

        @Override
        protected void setValue(Object value) {
            setText(value instanceof Number number ? humanSize(number.longValue()) : "");
        }
    }

    /** Formats the row sorter's raw timestamp, leaving entries without one blank. */
    private static final class DateCellRenderer extends RecentCellRenderer {
        @Override
        public Component getTableCellRendererComponent(javax.swing.JTable table, Object value, boolean selected,
                boolean focused, int row, int column) {
            Component component = super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            setBorder(javax.swing.BorderFactory.createEmptyBorder(0, 0, 0, UIScale.scale(FileTable.DATE_TRAILING_MARGIN)));
            return component;
        }

        @Override
        protected void setValue(Object value) {
            setText(value instanceof Number number && number.longValue() > 0 ? date(number.longValue()) : "");
        }
    }

    /** Emphasises files modified within the last 24 hours. */
    private static class RecentCellRenderer extends FileCellRenderer {
        @Override
        public Component getTableCellRendererComponent(javax.swing.JTable table, Object value, boolean selected,
                boolean focused, int row, int column) {
            Component component = super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            int modelRow = table.convertRowIndexToModel(row);
            FileBrowser.Entry entry = null;
            if (table.getModel() instanceof FileTableModel model && modelRow < model.getRowCount()) {
                entry = model.entryAt(modelRow);
            }
            boolean recent = entry != null && isRecent(entry);
            setFont(recent ? getFont().deriveFont(Font.BOLD) : table.getFont());
            if (!selected) {
                setForeground(recent ? Theme.ACCENT : table.getForeground());
            }
            return component;
        }
    }

    private static final class FileNameRenderer extends RecentCellRenderer {
        @Override
        public Component getTableCellRendererComponent(JTable table, Object value, boolean selected,
                boolean focused, int row, int column) {
            Component component = super.getTableCellRendererComponent(table, value, selected, focused, row, column);
            setFont(fileNameFont(getFont(), getText()));
            return component;
        }
    }

    private static boolean isRecent(FileBrowser.Entry entry) {
        return !entry.directory() && System.currentTimeMillis() - entry.modified() < 24 * 60 * 60 * 1000L;
    }

    private static final class IconRenderer extends FileCellRenderer {
        @Override
        protected void setValue(Object value) {
            setIcon(value instanceof javax.swing.Icon icon ? icon : null);
            setText(null);
            setHorizontalAlignment(SwingConstants.CENTER);
        }
    }
}
