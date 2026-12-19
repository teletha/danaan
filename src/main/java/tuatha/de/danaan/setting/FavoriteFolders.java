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
import java.util.Locale;

import laevatain.preference.Preferences;

/** Favourite paths, each optionally bound to a single number key and a launcher alias. */
public class FavoriteFolders extends Preferences {

    /** One favourite together with its number key and the word the launcher searches for. */
    public record Favorite(Path path, int shortcut, String alias) {
    }

    /** One line per favourite, in the form {@code path<TAB>shortcut<TAB>alias}. */
    public final Preference<String> favorites = initialize("");

    public static FavoriteFolders get() {
        return Preferences.of(FavoriteFolders.class);
    }

    /** Every favourite with its settings, in display order. */
    public static List<Favorite> all() {
        return List.copyOf(items());
    }

    public static List<Path> folders() {
        return items().stream().map(Favorite::path).toList();
    }

    /** The assigned number key, or -1 when none was chosen. */
    public static int shortcut(Path folder) {
        for (Favorite item : items()) {
            if (item.path().equals(folder)) {
                return item.shortcut();
            }
        }
        return -1;
    }

    /** The launcher alias, or an empty string when none was set. */
    public static String alias(Path folder) {
        for (Favorite item : items()) {
            if (item.path().equals(folder)) {
                return item.alias();
            }
        }
        return "";
    }

    /** Favorites whose alias matches the query, exact aliases first, then prefixes, then others. */
    public static List<Favorite> findByAlias(String query) {
        String term = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        if (term.isEmpty()) {
            return List.of();
        }
        List<Favorite> exact = new ArrayList<>();
        List<Favorite> prefix = new ArrayList<>();
        List<Favorite> partial = new ArrayList<>();
        for (Favorite favorite : items()) {
            String alias = favorite.alias().toLowerCase(Locale.ROOT);
            if (alias.isBlank() || !alias.contains(term)) {
                continue;
            }
            if (alias.equals(term)) {
                exact.add(favorite);
            } else if (alias.startsWith(term)) {
                prefix.add(favorite);
            } else {
                partial.add(favorite);
            }
        }
        List<Favorite> ordered = new ArrayList<>(exact.size() + prefix.size() + partial.size());
        ordered.addAll(exact);
        ordered.addAll(prefix);
        ordered.addAll(partial);
        return ordered;
    }

    /** The favorite assigned to a number key, or {@code null} when the slot is empty. */
    public static Path folderForShortcut(int key) {
        if (key >= 0 && key <= 9) {
            for (Favorite item : items()) {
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
        List<Favorite> items = items();
        items.add(new Favorite(folder.toAbsolutePath().normalize(), -1, ""));
        save(items);
    }

    public static void remove(Path folder) {
        List<Favorite> items = items();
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
        List<Favorite> items = items();
        for (int i = 0; i < items.size(); i++) {
            Favorite item = items.get(i);
            int value = item.path().equals(folder) ? key : (item.shortcut() == key ? -1 : item.shortcut());
            items.set(i, new Favorite(item.path(), value, item.alias()));
        }
        save(items);
    }

    /** Sets the alias the launcher searches for; an empty value removes it. */
    public static void alias(Path folder, String alias) {
        String cleaned = cleanAlias(alias);
        List<Favorite> items = items();
        for (int i = 0; i < items.size(); i++) {
            Favorite item = items.get(i);
            if (item.path().equals(folder)) {
                items.set(i, new Favorite(item.path(), item.shortcut(), cleaned));
                save(items);
                return;
            }
        }
    }

    private static String cleanAlias(String alias) {
        if (alias == null) {
            return "";
        }
        String cleaned = alias.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').strip();
        return cleaned.length() > 100 ? cleaned.substring(0, 100) : cleaned;
    }

    private static List<Favorite> items() {
        List<Favorite> items = new ArrayList<>();
        for (String line : get().favorites.get().split("\\R")) {
            if (line.isBlank()) {
                continue;
            }
            String[] fields = line.split("\t", -1);
            if (fields.length < 2 || fields[0].isBlank()) {
                continue;
            }
            try {
                Path path = Path.of(fields[0]);
                String key = fields[1];
                int shortcut = key.isBlank() ? -1 : Integer.parseInt(key);
                String alias = fields.length > 2 ? fields[2] : "";
                items.add(new Favorite(path, shortcut >= 0 && shortcut <= 9 ? shortcut : -1, alias));
            } catch (InvalidPathException | NumberFormatException ignored) {
                // A stale or platform-specific path is simply skipped.
            }
        }
        return items;
    }

    private static void save(List<Favorite> items) {
        StringBuilder saved = new StringBuilder();
        for (Favorite item : items) {
            saved.append(item.path()).append('\t').append(item.shortcut() < 0 ? "" : item.shortcut()).append('\t')
                    .append(item.alias()).append('\n');
        }
        get().favorites.set(saved.toString());
    }
}
