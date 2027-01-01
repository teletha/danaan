/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.ui;

import static tuatha.de.danaan.action.DanaanActions.*;

import java.awt.CardLayout;
import java.awt.Font;
import java.util.List;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.Icon;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.MenuSelectionManager;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;

import kiss.I;
import laevatain.ARXTextBinding;
import laevatain.api.ComponentHelper;
import laevatain.component.ARXButton;
import laevatain.component.ARXContextMenu;
import laevatain.component.ARXFlexPanel;
import laevatain.component.ARXLabel;
import laevatain.component.ARXMenuItem;
import laevatain.component.ARXPanel;
import laevatain.component.ARXScrollPane;
import laevatain.composite.ARXNavList;
import laevatain.composite.ARXSectionListPanel;
import laevatain.preference.Icons;
import laevatain.preference.Theme;
import laevatain.util.InspectorSupport;
import net.miginfocom.swing.MigLayout;
import tuatha.de.danaan.action.ActionId;
import tuatha.de.danaan.action.ActionSurface;
import tuatha.de.danaan.media.Folder;
import tuatha.de.danaan.media.LibraryStats;
import tuatha.de.danaan.media.PhotoFilter.SortOrder;
import tuatha.de.danaan.util.Translations;

/**
 * The navigation sidebar: a library list built from the reusable {@link ARXNavList} and the
 * registered folders, which use the virtualized {@link FolderList} so a library with tens of
 * thousands of directories paints only what the viewport shows. Captions are bound to live
 * translations from {@link I#translate(String, Object...)}.
 */
public final class Sidebar extends JPanel implements ComponentHelper<Sidebar> {
    /** The selected library view. */
    public enum Mode {
        ALL, FAVORITES, RECENT, FOLDER
    }
    /** Callbacks for navigation actions. */
    public interface Listener {
        void onSelect(Mode mode, long folderId);
        void onAddFolder();
        void onRescanFolder(long folderId);
        void onSortFolder(long folderId, SortOrder sort);
        void onRenameFolder(long folderId);
        void onRemoveFolder(long folderId);
        void onRemoveFolders(List<Long> folderIds);
        void onDeleteFolderFromDisk(List<Long> folderIds);
        void onRevealFolder(long folderId);
        void onEditFolderTags(long folderId);
        void onManageTags();
    }
    private final ARXNavList library = new ARXNavList();
    private final FolderList folders = new FolderList();
    private final JPanel folderCard = new ARXPanel(new CardLayout());
    private final JLabel folderCount = new ARXLabel()
            .font(Theme.font(Font.PLAIN, 11)).color(Theme.MUTED);
    private Listener listener = new Listener() {
        @Override
        public void onSelect(Mode mode, long folderId) {
        }
        @Override
        public void onAddFolder() {
        }
        @Override
        public void onRescanFolder(long folderId) {
        }
        @Override
        public void onSortFolder(long folderId, SortOrder sort) {
        }
        @Override
        public void onRenameFolder(long folderId) {
        }
        @Override
        public void onRemoveFolder(long folderId) {
        }
        @Override
        public void onRemoveFolders(List<Long> folderIds) {
        }
        @Override
        public void onDeleteFolderFromDisk(List<Long> folderIds) {
        }
        @Override
        public void onRevealFolder(long folderId) {
        }
        @Override
        public void onEditFolderTags(long folderId) {
        }
        @Override
        public void onManageTags() {
        }
    };
    private Mode mode = Mode.ALL;
    private long folderId = -1;
    public Sidebar() {
        layout(new MigLayout("insets 0, gap 0, fill, flowy, hideMode 3")).background(Theme.SIDEBAR)
                .preferredSize(246, 600);
        ARXFlexPanel top = new ARXFlexPanel().vertical().gap(0).padding(18, 16, 8, 16);
        top.setOpaque(false);
        // The captions are written in English; each row binds its own live translation, so a
        // language change reaches them without a restart and without ARXLang callbacks here.
        library.bindSection(I.translate("Library"));
        library.add("ALL", I.translate("All photos"), Icons.grid());
        library.add("FAVORITES", I.translate("Favorites"), Icons.star());
        library.add("RECENT", I.translate("Recent photos"), Icons.clock());
        library.onSelect(key -> select(Mode.valueOf(key), -1));
        // A vertical flex column hands a child only what it asked for and centres the sliver, so the
        // list goes into a stretching holder: the rows then span the sidebar instead of parking on
        // the right.
        ARXFlexPanel libraryHolder = new ARXFlexPanel().grow(library);
        top.stretch(libraryHolder);
        top.add(Box.createVerticalStrut(18));
        add(top, "growx");
        folders.setMenu(this::folderMenu);
        folders.setOnSelect(folder -> select(Mode.FOLDER, folder.id()));
        REGISTRY.on(folders, ActionSurface.LIBRARY_FOLDER_LIST, JComponent.WHEN_FOCUSED,
                () -> folders.isShowing() && MenuSelectionManager.defaultManager().getSelectedPath().length == 0)
                .bind(ActionId.LIBRARY_SELECT_FOLDER, () -> performFolderAction(ActionId.LIBRARY_SELECT_FOLDER, null, null))
                .bind(ActionId.LIBRARY_REMOVE_FOLDER, () -> performFolderAction(ActionId.LIBRARY_REMOVE_FOLDER, null, null))
                .bind(ActionId.LIBRARY_SORT_FOLDER_BY_NAME, () -> performFolderAction(ActionId.LIBRARY_SORT_FOLDER_BY_NAME, null, null))
                .bind(ActionId.LIBRARY_SORT_FOLDER_NEWEST, () -> performFolderAction(ActionId.LIBRARY_SORT_FOLDER_NEWEST, null, null))
                .bind(ActionId.LIBRARY_SORT_FOLDER_OLDEST, () -> performFolderAction(ActionId.LIBRARY_SORT_FOLDER_OLDEST, null, null))
                .bind(ActionId.LIBRARY_SORT_FOLDER_BY_SIZE, () -> performFolderAction(ActionId.LIBRARY_SORT_FOLDER_BY_SIZE, null, null))
                .bind(ActionId.LIBRARY_RENAME_FOLDER, () -> performFolderAction(ActionId.LIBRARY_RENAME_FOLDER, null, null))
                .bind(ActionId.LIBRARY_EDIT_FOLDER_TAGS, () -> performFolderAction(ActionId.LIBRARY_EDIT_FOLDER_TAGS, null, null))
                .bind(ActionId.LIBRARY_RESCAN_FOLDER, () -> performFolderAction(ActionId.LIBRARY_RESCAN_FOLDER, null, null))
                .bind(ActionId.LIBRARY_REVEAL_FOLDER, () -> performFolderAction(ActionId.LIBRARY_REVEAL_FOLDER, null, null))
                .bind(ActionId.LIBRARY_DELETE_FOLDER_FROM_DISK, () -> performFolderAction(ActionId.LIBRARY_DELETE_FOLDER_FROM_DISK, null, null));
        String title = Translations.text("Folders");
        var actions = List.of(
                PRESENTATION.buttonFactory(ActionId.MANAGE_TAGS, I.translate("Tags"), Icons.tag(13, Theme.MUTED),
                        ARXButton.Variant.SECONDARY, () -> listener.onManageTags()),
                PRESENTATION.buttonFactory(ActionId.OPEN_SCAN_FOLDERS, null, Icons.plus(),
                        ARXButton.Variant.SECONDARY, () -> listener.onAddFolder()));
        ARXLabel empty = new ARXLabel(I.translate("No folders are registered"));
        empty.setForeground(Theme.FAINT);
        empty.setFont(Theme.font(Font.PLAIN, 11));
        empty.setBorder(BorderFactory.createEmptyBorder(10, 12, 0, 0));
        folderCard.setOpaque(true);
        folderCard.setBackground(Theme.SIDEBAR);
        ARXSectionListPanel listPanel = new ARXSectionListPanel(title, folderCount, folders.scrolled(), actions);
        ARXSectionListPanel emptyPanel = new ARXSectionListPanel(title, folderCount, new ARXScrollPane(empty), actions);
        for (ARXSectionListPanel pane : new ARXSectionListPanel[] {listPanel, emptyPanel}) {
            pane.padding(0, 16, 8, 16);
        }
        folderCard.add(listPanel, "list");
        folderCard.add(emptyPanel, "empty");
        add(folderCard, "grow, push");
        InspectorSupport.register(this);
    }
    public void setListener(Listener listener) {
        this.listener = listener == null ? this.listener : listener;
    }
    private void select(Mode mode, long folderId) {
        this.mode = mode;
        this.folderId = folderId;
        updateSelection();
        listener.onSelect(mode, folderId);
    }
    /** Highlights a folder from outside without feeding a selection event back to the window. */
    public void selectFolderSilently(long id) {
        if (mode == Mode.FOLDER && folderId == id) {
            return;
        }
        mode = Mode.FOLDER;
        folderId = id;
        updateSelection();
        folders.reveal(id);
    }
    /**
     * Replaces the navigation data.
     *
     * @param stats library counters
     * @param registered the registered folders
     * @param mode the active mode
     * @param folderId the active folder, or -1
     */
    public void setData(LibraryStats stats, List<Folder> registered, Mode mode, long folderId) {
        this.mode = mode;
        this.folderId = folderId;
        library.row("ALL").setTrailing(Integer.toString(stats.photos()));
        library.row("FAVORITES").setTrailing(Integer.toString(stats.favorites()));
        library.row("RECENT").setTrailing(Integer.toString(stats.recent()));
        folderCount.setText(Integer.toString(registered.size()));
        // The rows are virtualized now, so a refresh only replaces records and repaints the cells
        // on screen. Keeping the first visible row stable means a scan which appends a folder far
        // below the viewport does not yank the rail back to the top.
        int firstVisible = folders.getFirstVisibleIndex();
        boolean hadFocus = folders.isFocusOwner();
        folders.setFolders(registered);
        updateSelection();
        showFolders(!registered.isEmpty());
        SwingUtilities.invokeLater(() -> {
            int size = folders.getModel().getSize();
            if (firstVisible >= 0 && size > 0) {
                folders.ensureIndexIsVisible(Math.min(firstVisible, size - 1));
            }
            if (mode == Mode.FOLDER) {
                folders.reveal(folderId);
            }
            if (hadFocus) {
                folders.requestFocusInWindow();
            }
        });
    }
    /** Swaps between the folder list and the empty hint. */
    private void showFolders(boolean visible) {
        ((CardLayout) folderCard.getLayout()).show(folderCard, visible ? "list" : "empty");
    }
    /** Removes every folder selected in the rail; a plain click still navigates to one folder. */
    private void removeSelectedFolders(List<Folder> folders) {
        if (folders.isEmpty()) {
            return;
        }
        listener.onRemoveFolders(folders.stream().map(Folder::id).toList());
    }
    /** isPopupTrigger is platform specific: only one of press and release reports it. */
    private JPopupMenu folderMenu(Folder folder) {
        // A right-click on a row which is part of a multi-selection applies to the whole selection.
        List<Folder> selected = folders.selectedFolders();
        List<Folder> targets = selected.size() > 1 && selected.contains(folder) ? selected : List.of(folder);
        return ARXContextMenu.of(m -> {
            m.menu(I.translate("Sort order"), Icons.sortOrder(), sub -> {
                for (SortOrder sort : SortOrder.values()) {
                    boolean current = sort == folder.sort();
                    ActionId action = sortAction(sort);
                    sub.radio(sortLabel(sort), sortIcon(sort)).shortcut(PRESENTATION.shortcutText(action))
                            .selected(current).action(() -> performFolderAction(action, folder, targets));
                }
            });
            m.separator();
            m.menu(I.translate("Rename"), Icons.pencil()).shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_RENAME_FOLDER))
                    .action(() -> performFolderAction(ActionId.LIBRARY_RENAME_FOLDER, folder, targets));
            m.menu(I.translate("Edit tags…"), Icons.tag()).shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_EDIT_FOLDER_TAGS))
                    .action(() -> performFolderAction(ActionId.LIBRARY_EDIT_FOLDER_TAGS, folder, targets));
            m.menu(I.translate("Rescan"), Icons.refresh()).shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_RESCAN_FOLDER))
                    .action(() -> performFolderAction(ActionId.LIBRARY_RESCAN_FOLDER, folder, targets));
            m.menu(I.translate("Open in Explorer"), Icons.folder()).shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_REVEAL_FOLDER))
                    .action(() -> performFolderAction(ActionId.LIBRARY_REVEAL_FOLDER, folder, targets));
            m.separator();
            m.menu(I.translate("Remove from library"), Icons.close())
                    .shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_REMOVE_FOLDER))
                    .action(() -> performFolderAction(ActionId.LIBRARY_REMOVE_FOLDER, folder, targets));
            m.menu(I.translate("Delete from disk"), Icons.trash(14, Theme.DANGER))
                    .shortcut(PRESENTATION.shortcutText(ActionId.LIBRARY_DELETE_FOLDER_FROM_DISK))
                    .action(() -> performFolderAction(ActionId.LIBRARY_DELETE_FOLDER_FROM_DISK, folder, targets));
        });
    }

    /** Runs a folder action with either the current keyboard selection or a context-menu target. */
    private void performFolderAction(ActionId action, Folder clicked, List<Folder> contextSelection) {
        Folder target = clicked != null ? clicked : folders.getSelectedValue();
        List<Folder> targets = contextSelection != null ? contextSelection : folders.selectedFolders();
        if (target == null) {
            return;
        }
        switch (action) {
        case LIBRARY_SELECT_FOLDER -> onFolderSelect(target);
        case LIBRARY_REMOVE_FOLDER -> removeSelectedFolders(targets.isEmpty() ? List.of(target) : targets);
        case LIBRARY_SORT_FOLDER_BY_NAME -> listener.onSortFolder(target.id(), SortOrder.NAME);
        case LIBRARY_SORT_FOLDER_NEWEST -> listener.onSortFolder(target.id(), SortOrder.DATE_NEWEST);
        case LIBRARY_SORT_FOLDER_OLDEST -> listener.onSortFolder(target.id(), SortOrder.DATE_OLDEST);
        case LIBRARY_SORT_FOLDER_BY_SIZE -> listener.onSortFolder(target.id(), SortOrder.SIZE);
        case LIBRARY_RENAME_FOLDER -> listener.onRenameFolder(target.id());
        case LIBRARY_EDIT_FOLDER_TAGS -> listener.onEditFolderTags(target.id());
        case LIBRARY_RESCAN_FOLDER -> (targets.isEmpty() ? List.of(target) : targets)
                .forEach(folder -> listener.onRescanFolder(folder.id()));
        case LIBRARY_REVEAL_FOLDER -> listener.onRevealFolder(target.id());
        case LIBRARY_DELETE_FOLDER_FROM_DISK -> listener.onDeleteFolderFromDisk(
                (targets.isEmpty() ? List.of(target) : targets).stream().map(Folder::id).toList());
        default -> throw new IllegalArgumentException("Unsupported folder action: " + action);
        }
    }

    private void onFolderSelect(Folder folder) {
        select(Mode.FOLDER, folder.id());
    }

    private static ActionId sortAction(SortOrder order) {
        return switch (order) {
        case NAME -> ActionId.LIBRARY_SORT_FOLDER_BY_NAME;
        case DATE_NEWEST -> ActionId.LIBRARY_SORT_FOLDER_NEWEST;
        case DATE_OLDEST -> ActionId.LIBRARY_SORT_FOLDER_OLDEST;
        case SIZE -> ActionId.LIBRARY_SORT_FOLDER_BY_SIZE;
        };
    }
    /** The shared captions for sort options in the library menus. */
    static kiss.Variable<String> sortLabel(SortOrder order) {
        return I.translate(switch (order) {
        case NAME -> "By name";
        case DATE_NEWEST -> "Newest first";
        case DATE_OLDEST -> "Oldest first";
        case SIZE -> "By size";
        });
    }
    /** The icon that represents each sort order in menus. */
    private static Icon sortIcon(SortOrder order) {
        return switch (order) {
        case NAME -> Icons.sortName();
        case DATE_NEWEST -> Icons.sortNewestFirst();
        case DATE_OLDEST -> Icons.sortOldestFirst();
        case SIZE -> Icons.sortBySize();
        };
    }
    /** A menu item whose English caption is translated on the way in. */
    private javax.swing.JMenuItem item(String sentence, Runnable action) {
        return item(new ARXMenuItem(I.translate(sentence)), action);
    }
    /** The same, with a leading icon; the caption is still a live translation. */
    private javax.swing.JMenuItem item(String sentence, Icon icon, Runnable action) {
        return item(new ARXMenuItem(I.translate(sentence), icon), action);
    }
    private static javax.swing.JMenuItem item(javax.swing.JMenuItem item, Runnable action) {
        item.addActionListener(event -> action.run());
        return item;
    }
    private void updateSelection() {
        library.setSelected(mode == Mode.FOLDER ? null : mode.name());
        folders.setSelectedId(mode == Mode.FOLDER ? folderId : -1);
    }
}
