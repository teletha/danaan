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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FavoriteFoldersTest {

    @Test
    void storesAliasAlongsideShortcutAndFindsItFromTheLauncher(@TempDir Path root) throws Exception {
        FavoriteFolders settings = FavoriteFolders.get();
        String original = settings.favorites.get();
        try {
            Path work = Files.createDirectories(root.resolve("work"));
            Path docs = Files.createDirectories(root.resolve("docs"));
            settings.favorites.set("");
            FavoriteFolders.add(work);
            FavoriteFolders.add(docs);
            FavoriteFolders.shortcut(work, 2);
            FavoriteFolders.alias(work, "work");
            FavoriteFolders.alias(docs, "  work\tdocs  ");

            assertEquals("work docs", FavoriteFolders.alias(docs), "tabs and surrounding spaces are cleaned");
            assertEquals(2, FavoriteFolders.shortcut(work));

            List<FavoriteFolders.Favorite> found = FavoriteFolders.findByAlias("WORK");
            assertEquals(List.of(work, docs), found.stream().map(FavoriteFolders.Favorite::path).toList(),
                    "an exact alias comes before a prefix match");

            FavoriteFolders.shortcut(work, -1);
            assertEquals("work", FavoriteFolders.alias(work), "changing the shortcut keeps the alias");
            FavoriteFolders.alias(work, "");
            assertEquals("", FavoriteFolders.alias(work));
            assertTrue(FavoriteFolders.findByAlias("work").stream().noneMatch(favorite -> favorite.path().equals(work)),
                    "a cleared alias is not searchable");
        } finally {
            settings.favorites.set(original);
        }
    }

    @Test
    void readsLegacyTwoColumnLinesWithoutAlias(@TempDir Path root) {
        FavoriteFolders settings = FavoriteFolders.get();
        String original = settings.favorites.get();
        try {
            Path folder = root.resolve("legacy");
            settings.favorites.set(folder + "\t3\n");

            assertEquals(3, FavoriteFolders.shortcut(folder));
            assertEquals("", FavoriteFolders.alias(folder));
            assertEquals(List.of(folder), FavoriteFolders.folders());
        } finally {
            settings.favorites.set(original);
        }
    }
}
