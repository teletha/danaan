/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.action;

import java.awt.event.KeyEvent;
import java.util.List;

import javax.swing.KeyStroke;

import laevatain.action.ActionDefinition;

/** Stable identifiers and presentation defaults for ToyBox's user-facing actions. */
public enum ActionId implements ActionDefinition {
    TOGGLE_INSPECTOR(ActionCategory.APPLICATION, ActionSurface.APPLICATION, "Toggle UI inspector", "control shift X"),
    SHOW_INSPECTOR(ActionCategory.APPLICATION, ActionSurface.APPLICATION, "Toggle inspector panel", "control I"),
    TOGGLE_DARK_MODE(ActionCategory.APPLICATION, ActionSurface.APPLICATION, "Toggle dark mode", "control shift D"),
    OPEN_SCAN_FOLDERS(ActionCategory.APPLICATION, ActionSurface.APPLICATION, "Manage watched folders", "control O"),
    SCAN_ALL(ActionCategory.APPLICATION, ActionSurface.APPLICATION, "Rescan library", "F5"),
    OPEN_SETTINGS(ActionCategory.APPLICATION, ActionSurface.APPLICATION, "Settings"),
    OPEN_TASKS(ActionCategory.APPLICATION, ActionSurface.APPLICATION, "Tasks"),
    OPEN_LAUNCHER(ActionCategory.APPLICATION, ActionSurface.APPLICATION, "Launcher"),
    RESTART(ActionCategory.APPLICATION, ActionSurface.APPLICATION, "Restart", "control shift R"),
    QUIT(ActionCategory.APPLICATION, ActionSurface.APPLICATION, "Quit", "control Q"),
    SHOW_ALL_PHOTOS(ActionCategory.LIBRARY, ActionSurface.APPLICATION, "All photos", "control 1"),
    SHOW_FAVORITES(ActionCategory.LIBRARY, ActionSurface.APPLICATION, "Favorites", "control 2"),
    SHOW_RECENT_PHOTOS(ActionCategory.LIBRARY, ActionSurface.APPLICATION, "Recent photos", "control 3"),
    START_SLIDESHOW(ActionCategory.LIBRARY, ActionSurface.APPLICATION, "Slideshow", "F11"),
    FOCUS_SEARCH(ActionCategory.LIBRARY, ActionSurface.APPLICATION, "Focus search", "control F"),
    MANAGE_TAGS(ActionCategory.LIBRARY, ActionSurface.APPLICATION, "Manage tags", "control T"),

    FILE_BACK(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Back", "B"),
    FILE_FORWARD(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Forward", "N"),
    FILE_UP(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Go to parent folder", "A"),
    FILE_REFRESH(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Refresh"),
    FILE_SEARCH(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Search in this folder", "control F"),
    FILE_OPEN(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Open", "ENTER"),
    FILE_ADD_TAB(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Add folder as a tab"),
    FILE_NEW_FOLDER(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "New folder", "K"),
    FILE_NEW_FILE(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "New file", "shift K"),
    FILE_TOGGLE_FAVORITE(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Add to favorites"),
    FILE_COPY_NAME(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Copy file name"),
    FILE_COPY_PATH(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Copy full path"),
    FILE_OPEN_WITH(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Open with the default app"),
    FILE_SELECT_APP(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Select an app and open"),
    FILE_RUN_AS_ADMIN(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Run as administrator"),
    FILE_OPEN_FAVORITE_0(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Open favorite slot 0", "0", "shift 0"),
    FILE_OPEN_FAVORITE_1(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Open favorite slot 1", "1", "shift 1"),
    FILE_OPEN_FAVORITE_2(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Open favorite slot 2", "2", "shift 2"),
    FILE_OPEN_FAVORITE_3(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Open favorite slot 3", "3", "shift 3"),
    FILE_OPEN_FAVORITE_4(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Open favorite slot 4", "4", "shift 4"),
    FILE_OPEN_FAVORITE_5(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Open favorite slot 5", "5", "shift 5"),
    FILE_OPEN_FAVORITE_6(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Open favorite slot 6", "6", "shift 6"),
    FILE_OPEN_FAVORITE_7(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Open favorite slot 7", "7", "shift 7"),
    FILE_OPEN_FAVORITE_8(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Open favorite slot 8", "8", "shift 8"),
    FILE_OPEN_FAVORITE_9(ActionCategory.NAVIGATION, ActionSurface.FILE_MANAGER, "Open favorite slot 9", "9", "shift 9"),
    FILE_COPY(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Copy to folder…", "C"),
    FILE_COPY_TO_CLIPBOARD(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Copy", "control C"),
    FILE_PASTE(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Paste", "control V"),
    FILE_CUT_TO_CLIPBOARD(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Cut", "control X"),
    FILE_MOVE(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Move selected items", "M"),
    FILE_RENAME(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Rename", "R"),
    FILE_DELETE(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Delete", "D"),
    FILE_COMPRESS(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Compress to ZIP", "P"),
    FILE_EXTRACT(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Extract here", "U"),
    FILE_OPEN_TERMINAL(ActionCategory.FILE, ActionSurface.FILE_MANAGER, "Open terminal here"),

    LIBRARY_OPEN(ActionCategory.LIBRARY, ActionSurface.LIBRARY, "Open", "ENTER", "SPACE"),
    LIBRARY_FAVORITE(ActionCategory.LIBRARY, ActionSurface.LIBRARY, "Add to favorites"),
    LIBRARY_REVEAL(ActionCategory.LIBRARY, ActionSurface.LIBRARY, "Open in Explorer"),
    LIBRARY_COPY_PATH(ActionCategory.LIBRARY, ActionSurface.LIBRARY, "Copy path"),
    LIBRARY_RELOAD(ActionCategory.LIBRARY, ActionSurface.LIBRARY, "Reload"),
    LIBRARY_REMOVE(ActionCategory.LIBRARY, ActionSurface.LIBRARY, "Remove from library", "DELETE"),
    LIBRARY_DELETE_FROM_DISK(ActionCategory.LIBRARY, ActionSurface.LIBRARY, "Delete from disk"),
    LIBRARY_LEFT(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Select previous item", "LEFT"),
    LIBRARY_RIGHT(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Select next item", "RIGHT"),
    LIBRARY_UP(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Select item above", "UP"),
    LIBRARY_DOWN(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Select item below", "DOWN"),
    LIBRARY_EXTEND_LEFT(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Extend selection left", "shift LEFT"),
    LIBRARY_EXTEND_RIGHT(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Extend selection right", "shift RIGHT"),
    LIBRARY_EXTEND_UP(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Extend selection up", "shift UP"),
    LIBRARY_EXTEND_DOWN(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Extend selection down", "shift DOWN"),
    LIBRARY_SELECT_ALL(ActionCategory.LIBRARY, ActionSurface.LIBRARY, "Select all", "control A", "meta A"),
    LIBRARY_CLEAR_SELECTION(ActionCategory.LIBRARY, ActionSurface.LIBRARY, "Clear selection", "shift ESCAPE"),
    LIBRARY_FIRST(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Select first item", "HOME"),
    LIBRARY_LAST(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Select last item", "END"),
    LIBRARY_EXTEND_FIRST(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Extend selection to first item", "shift HOME"),
    LIBRARY_EXTEND_LAST(ActionCategory.NAVIGATION, ActionSurface.LIBRARY, "Extend selection to last item", "shift END"),
    LIBRARY_SELECT_FOLDER(ActionCategory.NAVIGATION, ActionSurface.LIBRARY_FOLDER_LIST, "Select folder", "ENTER", "SPACE"),
    LIBRARY_REMOVE_FOLDER(ActionCategory.LIBRARY, ActionSurface.LIBRARY_FOLDER_LIST, "Remove from library", "DELETE"),
    LIBRARY_SORT_FOLDER_BY_NAME(ActionCategory.LIBRARY, ActionSurface.LIBRARY_FOLDER_LIST, "Sort by name"),
    LIBRARY_SORT_FOLDER_NEWEST(ActionCategory.LIBRARY, ActionSurface.LIBRARY_FOLDER_LIST, "Sort newest first"),
    LIBRARY_SORT_FOLDER_OLDEST(ActionCategory.LIBRARY, ActionSurface.LIBRARY_FOLDER_LIST, "Sort oldest first"),
    LIBRARY_SORT_FOLDER_BY_SIZE(ActionCategory.LIBRARY, ActionSurface.LIBRARY_FOLDER_LIST, "Sort by size"),
    LIBRARY_RENAME_FOLDER(ActionCategory.LIBRARY, ActionSurface.LIBRARY_FOLDER_LIST, "Rename folder"),
    LIBRARY_EDIT_FOLDER_TAGS(ActionCategory.LIBRARY, ActionSurface.LIBRARY_FOLDER_LIST, "Edit folder tags"),
    LIBRARY_RESCAN_FOLDER(ActionCategory.LIBRARY, ActionSurface.LIBRARY_FOLDER_LIST, "Rescan folder"),
    LIBRARY_REVEAL_FOLDER(ActionCategory.LIBRARY, ActionSurface.LIBRARY_FOLDER_LIST, "Open folder in Explorer"),
    LIBRARY_DELETE_FOLDER_FROM_DISK(ActionCategory.LIBRARY, ActionSurface.LIBRARY_FOLDER_LIST, "Delete folder from disk"),
    LIBRARY_DELETE_TAG(ActionCategory.LIBRARY, ActionSurface.LIBRARY_TAG_MANAGER, "Delete tag", "DELETE"),
    LIBRARY_SAVE_CAPTION(ActionCategory.LIBRARY, ActionSurface.LIBRARY_INSPECTOR, "Save caption", "control ENTER"),

    VIEWER_PREVIOUS(ActionCategory.NAVIGATION, ActionSurface.VIEWER, "Previous item", "LEFT"),
    VIEWER_NEXT(ActionCategory.NAVIGATION, ActionSurface.VIEWER, "Next item", "RIGHT"),
    VIEWER_CLOSE(ActionCategory.VIEWER, ActionSurface.VIEWER, "Close viewer", "ESCAPE"),
    VIEWER_DELETE(ActionCategory.VIEWER, ActionSurface.VIEWER, "Delete photo", "DELETE"),
    VIEWER_AI_EDIT(ActionCategory.VIEWER, ActionSurface.VIEWER, "Edit with AI"),
    VIEWER_PLAY_PAUSE(ActionCategory.VIEWER, ActionSurface.VIEWER, "Play or pause", "SPACE", "K", "P"),
    VIEWER_STOP_SLIDESHOW(ActionCategory.VIEWER, ActionSurface.VIEWER, "Stop slideshow"),
    VIEWER_ZOOM_IN(ActionCategory.VIEWER, ActionSurface.VIEWER, "Zoom in", "PLUS", "ADD"),
    VIEWER_ZOOM_OUT(ActionCategory.VIEWER, ActionSurface.VIEWER, "Zoom out", "MINUS", "SUBTRACT"),
    VIEWER_SEEK_BACK(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek back 10 seconds", "J"),
    VIEWER_SEEK_FORWARD(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek forward 10 seconds", "L"),
    VIEWER_PREVIOUS_CHAPTER(ActionCategory.VIEWER, ActionSurface.VIEWER, "Previous chapter", key(KeyEvent.VK_OPEN_BRACKET)),
    VIEWER_NEXT_CHAPTER(ActionCategory.VIEWER, ActionSurface.VIEWER, "Next chapter", key(KeyEvent.VK_CLOSE_BRACKET)),
    VIEWER_MUTE(ActionCategory.VIEWER, ActionSurface.VIEWER, "Toggle mute", "M"),
    VIEWER_SUBTITLE(ActionCategory.VIEWER, ActionSurface.VIEWER, "Toggle subtitles", "C"),
    VIEWER_VOLUME_UP(ActionCategory.VIEWER, ActionSurface.VIEWER, "Increase volume", "UP"),
    VIEWER_VOLUME_DOWN(ActionCategory.VIEWER, ActionSurface.VIEWER, "Decrease volume", "DOWN"),
    VIEWER_SEEK_0(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek to 0%", "0"),
    VIEWER_SEEK_1(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek to 10%", "1"),
    VIEWER_SEEK_2(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek to 20%", "2"),
    VIEWER_SEEK_3(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek to 30%", "3"),
    VIEWER_SEEK_4(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek to 40%", "4"),
    VIEWER_SEEK_5(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek to 50%", "5"),
    VIEWER_SEEK_6(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek to 60%", "6"),
    VIEWER_SEEK_7(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek to 70%", "7"),
    VIEWER_SEEK_8(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek to 80%", "8"),
    VIEWER_SEEK_9(ActionCategory.VIEWER, ActionSurface.VIEWER, "Seek to 90%", "9"),
    VIEWER_FIT(ActionCategory.VIEWER, ActionSurface.VIEWER, "Fit to window", "F"),
    VIEWER_SPEED_DOWN(ActionCategory.VIEWER, ActionSurface.VIEWER, "Decrease playback speed", "shift COMMA"),
    VIEWER_SPEED_UP(ActionCategory.VIEWER, ActionSurface.VIEWER, "Increase playback speed", "shift PERIOD"),
    VIEWER_HELP(ActionCategory.VIEWER, ActionSurface.VIEWER, "Show keyboard shortcuts", "shift SLASH");

    private final ActionCategory category;

    private final ActionSurface surface;

    private final String label;

    private final List<KeyStroke> defaultShortcuts;

    ActionId(ActionCategory category, ActionSurface surface, String label, String... shortcuts) {
        this(category, surface, label, ActionDefinition.keys(shortcuts));
    }

    ActionId(ActionCategory category, ActionSurface surface, String label, List<KeyStroke> shortcuts) {
        this.category = category;
        this.surface = surface;
        this.label = label;
        this.defaultShortcuts = List.copyOf(shortcuts);
    }

    private static List<KeyStroke> key(int code) {
        return List.of(KeyStroke.getKeyStroke(code, 0));
    }

    public ActionCategory category() {
        return category;
    }

    @Override
    public String id() {
        return name();
    }

    @Override
    public String categoryLabel() {
        return category.label();
    }

    @Override
    public ActionSurface surface() {
        return surface;
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public List<KeyStroke> defaultShortcuts() {
        return defaultShortcuts;
    }
}
