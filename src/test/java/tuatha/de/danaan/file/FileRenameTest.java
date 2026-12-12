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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.sun.nio.file.ExtendedOpenOption;

import tuatha.de.danaan.file.FileRename;
import tuatha.de.danaan.file.FileRename.Change;
import tuatha.de.danaan.file.FileRename.Item;
import tuatha.de.danaan.file.FileRename.LetterCase;
import tuatha.de.danaan.file.FileRename.Problem;
import tuatha.de.danaan.file.FileRename.Rules;
import tuatha.de.danaan.file.FileRename.Scope;
import tuatha.de.danaan.file.FileRename.Width;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileRenameTest {

    @TempDir
    Path directory;

    @Test
    void appliesThePreviewedNamesAndLeavesExcludedItemsAlone() throws IOException {
        Path first = file("IMG-12.JPG", "first");
        Path excluded = file("IMG-19.JPG", "excluded");
        Path folder = Files.createDirectory(directory.resolve("IMG-20"));
        Files.writeString(folder.resolve("nested.txt"), "nested");
        var rules = new Rules(null, "img-(\\d+)", "Photo-$1", true, false, true, Scope.NAME, Width.KEEP, Width.KEEP, LetterCase.LOWER, true, 7, 2);
        var preview = FileRename.preview(List.of(new Item(first, false), new Item(excluded, false), new Item(folder, true)),
                Set.of(excluded), rules);

        assertEquals(List.of("photo-12-07.JPG", "IMG-19.JPG", "photo-20-08"), preview.rows().stream().map(FileRename.Row::name).toList());
        assertTrue(Files.exists(first));
        FileRename.apply(preview.changes());
        assertEquals("first", Files.readString(directory.resolve("photo-12-07.JPG")));
        assertEquals("excluded", Files.readString(excluded));
        assertEquals("nested", Files.readString(directory.resolve("photo-20-08/nested.txt")));
    }

    @Test
    void rejectsDuplicateTargetsAndNamesThatEscapeTheDirectory() throws IOException {
        var items = List.of(new Item(file("first.txt", "first"), false), new Item(file("second.txt", "second"), false));
        var duplicate = FileRename.preview(items, Set.of(),
                new Rules(null, ".+", "same", true, false, false, Scope.NAME, Width.KEEP, Width.KEEP, LetterCase.KEEP, false, 1, 2));
        assertEquals(List.of(Problem.DUPLICATE, Problem.DUPLICATE), duplicate.rows().stream().map(FileRename.Row::problem).toList());
        assertTrue(duplicate.changes().isEmpty());

        var outside = FileRename.preview(items.subList(0, 1), Set.of(),
                new Rules("../outside.txt", "", "", false, false, false, Scope.FULL, Width.KEEP, Width.KEEP, LetterCase.KEEP, false, 1, 2));
        assertEquals(Problem.INVALID_NAME, outside.rows().getFirst().problem());
        assertTrue(outside.changes().isEmpty());
    }

    @Test
    void rechecksForABlockedTargetBeforeMovingAnyFiles() throws IOException {
        Path first = file("first.txt", "first");
        Path second = file("second.txt", "second");
        var preview = FileRename.preview(List.of(new Item(first, false), new Item(second, false)), Set.of(),
                new Rules(null, "txt", "bak", false, false, true, Scope.EXTENSION, Width.KEEP, Width.KEEP, LetterCase.KEEP, false, 1, 2));
        assertEquals(2, preview.changes().size());
        Path blocking = file("second.bak", "keep");

        assertThrows(IOException.class, () -> FileRename.apply(preview.changes()));
        assertEquals("first", Files.readString(first));
        assertEquals("second", Files.readString(second));
        assertEquals("keep", Files.readString(blocking));
        assertFalse(Files.exists(directory.resolve("first.bak")));
    }

    @Test
    void swapsNamesWithoutOverwritingEitherItemAndPreservesCaseChanges() throws IOException {
        Path first = file("first.txt", "one");
        Path second = file("second.txt", "two");
        FileRename.apply(List.of(new Change(first, second), new Change(second, first)));
        assertEquals("two", Files.readString(first));
        assertEquals("one", Files.readString(second));

        FileRename.apply(List.of(new Change(first, directory.resolve("FIRST.TXT"))));
        assertEquals(List.of("FIRST.TXT", "second.txt"), names());
    }

    @Test
    void restoresItemsAlreadyStagedWhenTheNextSourceIsLocked() throws IOException {
        assumeTrue(directory.getFileSystem().getSeparator().equals("\\"));
        Path first = file("first.txt", "one");
        Path locked = file("locked.txt", "two");
        try (var handle = FileChannel.open(locked, StandardOpenOption.READ, ExtendedOpenOption.NOSHARE_DELETE)) {
            assertThrows(IOException.class, () -> FileRename.apply(List.of(
                    new Change(first, directory.resolve("new-first.txt")), new Change(locked, directory.resolve("new-second.txt")))));
        }
        assertEquals(List.of("first.txt", "locked.txt"), names());
        assertEquals("one", Files.readString(first));
        assertEquals("two", Files.readString(locked));
    }

    @Test
    void leavesArchiveFolderContentsIntactAndRenamesWritableEntries() throws IOException {
        try (var archive = FileSystems.newFileSystem(directory.resolve("items.zip"), Map.of("create", "true"))) {
            Path folder = Files.createDirectory(archive.getPath("/folder"));
            Path entry = Files.writeString(folder.resolve("before.txt"), "archive content");
            var preview = FileRename.preview(List.of(new Item(folder, true)), Set.of(),
                    new Rules("renamed", "", "", false, false, true, Scope.FULL, Width.KEEP, Width.KEEP, LetterCase.KEEP, false, 1, 2));
            assertEquals(Problem.ARCHIVE_FOLDER, preview.rows().getFirst().problem());
            assertTrue(preview.changes().isEmpty());
            assertThrows(IOException.class, () -> FileRename.apply(List.of(new Change(folder, archive.getPath("/renamed")))));

            Path target = folder.resolve("after.txt");
            FileRename.apply(List.of(new Change(entry, target)));
            assertFalse(Files.exists(entry));
            assertEquals("archive content", Files.readString(target));
        }
    }

    @Test
    void convertsAsciiAndKatakanaWidthsIndependentlyAndKeepsTheExtensionSeparator() throws IOException {
        var mixed = new Item(file("ＡＢ－￥１２　ﾊﾟﾝ café①.JPG", "first"), false);
        assertEquals("AB-¥12 ﾊﾟﾝ café①.JPG", converted(mixed, Scope.NAME, Width.HALF, Width.KEEP, LetterCase.KEEP));
        assertEquals("ＡＢ－￥１２　パン café①.JPG", converted(mixed, Scope.NAME, Width.KEEP, Width.FULL, LetterCase.KEEP));
        assertEquals("AB-¥12 パン café①.JPG", converted(mixed, Scope.NAME, Width.HALF, Width.FULL, LetterCase.KEEP));

        var full = new Item(file("Example-¥12 ガッツ・ヴォルフ.JPG", "second"), false);
        assertEquals("Ｅｘａｍｐｌｅ－￥１２　ｶﾞｯﾂ･ｳﾞｫﾙﾌ.ＪＰＧ",
                converted(full, Scope.FULL, Width.FULL, Width.HALF, LetterCase.KEEP));
    }

    @Test
    void titleCasesEachWordWithinTheSelectedNamePart() throws IOException {
        var item = new Item(file("hELLO_WORLD-003dEMO-dON'T.ＪＰＧ", "data"), false);
        assertEquals("Hello_World-003Demo-Don't.ＪＰＧ", converted(item, Scope.NAME, Width.KEEP, Width.KEEP, LetterCase.TITLE));
        assertEquals("hELLO_WORLD-003dEMO-dON'T.jpg", converted(item, Scope.EXTENSION, Width.HALF, Width.KEEP, LetterCase.LOWER));
    }

    @Test
    void halfWidthConversionCannotIntroduceAPathSeparator() throws IOException {
        var item = new Item(file("Ａ／Ｂ.txt", "data"), false);
        var preview = FileRename.preview(List.of(item), Set.of(), new Rules(null, "", "", false, false, true,
                Scope.NAME, Width.HALF, Width.KEEP, LetterCase.KEEP, false, 1, 2));
        assertEquals("A/B.txt", preview.rows().getFirst().name());
        assertEquals(Problem.INVALID_NAME, preview.rows().getFirst().problem());
        assertTrue(preview.changes().isEmpty());
    }

    private static String converted(Item item, Scope scope, Width ascii, Width kana, LetterCase letterCase) {
        var preview = FileRename.preview(List.of(item), Set.of(),
                new Rules(null, "", "", false, false, true, scope, ascii, kana, letterCase, false, 1, 2));
        assertEquals(1, preview.changes().size());
        return preview.rows().getFirst().name();
    }

    private Path file(String name, String text) throws IOException {
        return Files.writeString(directory.resolve(name), text);
    }

    private List<String> names() throws IOException {
        try (var paths = Files.list(directory)) {
            return paths.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }
}
