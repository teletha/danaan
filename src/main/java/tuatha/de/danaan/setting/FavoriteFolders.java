/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import laevatain.preference.Preferences;

/** Favourite paths, each optionally bound to a single number key on the home page. */
public class FavoriteFolders extends Preferences {

    private record Item(Path path, int shortcut) {
    }

    /** One line per favourite, in the form {@code path<TAB>shortcut}. */
    public final Preference<String> favorites = initialize("");

    public static FavoriteFolders get() {
        return Preferences.of(FavoriteFolders.class);
    }

    public static List<Path> folders() {
        return items().stream().map(Item::path).toList();
    }

    /** The assigned number key, or -1 when none was chosen. */
    public static int shortcut(Path folder) {
        for (Item item : items()) {
            if (item.path().equals(folder)) {
                return item.shortcut();
            }
        }
        return -1;
    }

    /** The favorite assigned to a number key, or {@code null} when the slot is empty. */
    public static Path folderForShortcut(int key) {
        if (key >= 0 && key <= 9) {
            for (Item item : items()) {
                if (item.shortcut() == key) {
                    return item.path();
                }
            }
        }
        return null;
    }

    public static boolean contains(Path folder) {
        return folders().stream().anyMatch(favorite -> favorite.equals(folder));
    }

    public static void add(Path folder) {
        if (folder == null || contains(folder)) {
            return;
        }
        List<Item> items = items();
        items.add(new Item(folder.toAbsolutePath().normalize(), -1));
        save(items);
    }

    public static void remove(Path folder) {
        List<Item> items = items();
        if (items.removeIf(item -> item.path().equals(folder))) {
            save(items);
        }
    }

    public static void toggle(Path folder) {
        if (contains(folder)) {
            remove(folder);
        } else {
            add(folder);
        }
    }

    /** Binds a number key to one favourite, clearing the same key from any other entry. */
    public static void shortcut(Path folder, int key) {
        List<Item> items = items();
        for (int i = 0; i < items.size(); i++) {
            Item item = items.get(i);
            int value = item.path().equals(folder) ? key : (item.shortcut() == key ? -1 : item.shortcut());
            items.set(i, new Item(item.path(), value));
        }
        save(items);
    }

    private static List<Item> items() {
        List<Item> items = new ArrayList<>();
        for (String line : get().favorites.get().split("\\R")) {
            int tab = line.lastIndexOf('\t');
            if (tab <= 0) {
                continue;
            }
            try {
                Path path = Path.of(line.substring(0, tab));
                String key = line.substring(tab + 1);
                int shortcut = key.isBlank() ? -1 : Integer.parseInt(key);
                items.add(new Item(path, shortcut >= 0 && shortcut <= 9 ? shortcut : -1));
            } catch (InvalidPathException | NumberFormatException ignored) {
                // A stale or platform-specific path is simply skipped.
            }
        }
        return items;
    }

    private static void save(List<Item> items) {
        StringBuilder saved = new StringBuilder();
        for (Item item : items) {
            saved.append(item.path()).append('\t').append(item.shortcut() < 0 ? "" : item.shortcut()).append('\n');
        }
        get().favorites.set(saved.toString());
    }
}
