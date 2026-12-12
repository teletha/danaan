/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import tuatha.de.danaan.setting.FileTabsSettings;

/** The pinned folders of the file manager, persisted as a vertical tab strip. */
public final class FileTabs {

    public interface Listener {
        void changed();
    }

    private final List<FileTab> tabs = new ArrayList<>();

    private final Listener listener;

    private int selected = -1;

    public FileTabs(Listener listener) {
        this.listener = listener;
        load();
    }

    public List<FileTab> tabs() {
        return tabs;
    }

    public int selectedIndex() {
        return selected;
    }

    public FileTab active() {
        return selected < 0 || selected >= tabs.size() ? null : tabs.get(selected);
    }

    public void add(Path folder) {
        tabs.add(new FileTab(folder, null));
        selected = tabs.size() - 1;
        changed();
    }

    /** Selects a tab showing this folder, returns to its pinned tab, or opens a new tab. */
    public void openFolder(Path folder) {
        FileLocation target = FileLocation.folder(folder);
        FileTab active = active();
        if (active != null && target.equals(active.current())) {
            return;
        }
        int pinned = -1;
        for (int i = 0; i < tabs.size(); i++) {
            FileTab tab = tabs.get(i);
            if (target.equals(tab.current())) {
                select(i);
                return;
            }
            if (pinned < 0 && target.path().equals(tab.root())) {
                pinned = i;
            }
        }
        if (pinned >= 0) {
            selected = pinned;
            navigate(target);
        } else {
            add(target.path());
        }
    }

    /** Opens the virtual home page in a new tab. */
    public void addHome() {
        tabs.add(FileTab.home());
        selected = tabs.size() - 1;
        changed();
    }

    /** Inserts a copy of the tab right after it and selects the copy. */
    public void duplicate(int index) {
        if (index < 0 || index >= tabs.size()) {
            return;
        }
        tabs.add(index + 1, tabs.get(index).duplicate());
        selected = index + 1;
        changed();
    }

    public void remove(int index) {
        if (index < 0 || index >= tabs.size()) {
            return;
        }
        tabs.remove(index);
        if (tabs.isEmpty()) {
            selected = -1;
        } else {
            selected = Math.min(selected, tabs.size() - 1);
        }
        changed();
    }

    public void select(int index) {
        if (index < 0 || index >= tabs.size() || selected == index) {
            return;
        }
        selected = index;
        changed();
    }

    public void rename(int index, String name) {
        if (index < 0 || index >= tabs.size()) {
            return;
        }
        tabs.get(index).displayName(name);
        changed();
    }

    public void move(int from, int to) {
        if (from < 0 || from >= tabs.size() || to < 0 || to >= tabs.size() || from == to) {
            return;
        }
        FileTab tab = tabs.remove(from);
        tabs.add(to, tab);
        selected = to;
        changed();
    }

    public void navigate(Path path) {
        navigate(FileLocation.folder(path));
    }

    public void navigate(FileLocation location) {
        FileTab tab = active();
        if (tab == null) {
            return;
        }
        tab.goTo(location);
        changed();
    }

    public boolean back() {
        FileTab tab = active();
        if (tab == null || !tab.back()) {
            return false;
        }
        changed();
        return true;
    }

    public boolean forward() {
        FileTab tab = active();
        if (tab == null || !tab.forward()) {
            return false;
        }
        changed();
        return true;
    }

    private void changed() {
        save();
        listener.changed();
    }

    private void load() {
        FileTabsSettings settings = FileTabsSettings.get();
        for (String line : settings.tabs.get().split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            if (fields.length < 6 || fields[0].isBlank()) {
                continue;
            }
            String root = fields[0];
            String name = fields[1].isBlank() ? null : fields[1];
            boolean custom = Boolean.parseBoolean(fields[2]);
            String current = fields[3];
            try {
                FileTab tab;
                if ("@home".equals(root)) {
                    tab = FileTab.home();
                    if (name != null && custom) {
                        tab.displayName(name);
                    }
                } else {
                    Path rootPath = Path.of(root);
                    tab = new FileTab(rootPath, custom ? name : null);
                }
                if (!current.isBlank()) {
                    tab.goTo(restore(current, fields));
                }
                tabs.add(tab);
            } catch (InvalidPathException ignored) {
                // A stale or platform-specific path is simply skipped.
            }
        }
        selected = tabs.isEmpty() ? -1 : Math.max(0, Math.min(settings.selected.get(), tabs.size() - 1));
    }

    private void save() {
        FileTabsSettings settings = FileTabsSettings.get();
        settings.selected.set(selected);
        StringBuilder saved = new StringBuilder();
        for (FileTab tab : tabs) {
            FileLocation current = tab.current();
            List<String> archive = archiveColumns(current.path());
            saved.append(tab.isHome() ? "@home" : tab.root()).append('\t')
                    .append(tab.displayName() == null ? "" : tab.displayName()).append('\t')
                    .append(tab.customName()).append('\t')
                    .append(current.key() == null ? "" : current.key()).append('\t')
                    .append(String.join("\t", archive)).append('\n');
        }
        settings.tabs.set(saved.toString());
    }

    /** Restores a remembered location, reopening an archive when the tab was inside one. */
    static FileLocation restore(String current, String[] fields) {
        FileLocation location = FileLocation.from(current);
        if (fields[4].isBlank()) {
            return location;
        }
        Path archive = Path.of(fields[4]);
        try {
            Path path = archive;
            for (int index = 5; index < fields.length; index++) {
                path = FileBrowser.restoreArchive(path, fields[index]);
            }
            return FileLocation.folder(path);
        } catch (Exception e) {
            // If a saved entry cannot be reopened, keep the tab at the outer archive.
            return FileLocation.folder(archive);
        }
    }

    /** Keeps the two old columns and adds one entry column per additional archive boundary. */
    static List<String> archiveColumns(Path path) {
        FileBrowser.ArchiveLocation archive = path == null ? null : FileBrowser.archiveLocation(path);
        if (archive == null) {
            return List.of("", "");
        }
        List<String> columns = new ArrayList<>();
        while (archive != null) {
            columns.addFirst(archive.entryPath(path));
            path = archive.file();
            archive = FileBrowser.archiveLocation(path);
        }
        columns.addFirst(path.toString());
        return columns;
    }
}
