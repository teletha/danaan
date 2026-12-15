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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class FileSearchTest {

    @Test
    void anEmptyQueryKeepsEveryEntry() {
        assertTrue(FileSearch.matches("anything.txt", (String) null));
        assertTrue(FileSearch.matches("anything.txt", ""));
        assertTrue(FileSearch.matches("anything.txt", "   "));
        assertEquals(List.of(), FileSearch.words("  \t "));
    }

    @Test
    void findsCaseInsensitivePartsOfAName() {
        assertTrue(FileSearch.matches("Report-2026.PDF", "report"));
        assertTrue(FileSearch.matches("Report-2026.PDF", "2026"));
        assertTrue(FileSearch.matches("Report-2026.PDF", ".pdf"));
        assertFalse(FileSearch.matches("Report-2026.PDF", "2006"));
        assertFalse(FileSearch.matches("Report-2026.PDF", "xlsx"));
    }

    @Test
    void everyWordMustAppearAndOrderDoesNotMatter() {
        assertTrue(FileSearch.matches("2026 report final.pdf", "report 2026"));
        assertTrue(FileSearch.matches("2026 report final.pdf", "FINAL   report"));
        assertFalse(FileSearch.matches("2026 report final.pdf", "report draft"));
        assertEquals(List.of("report", "2026"), FileSearch.words("  Report   2026 "));
    }

    @Test
    void handlesJapaneseNames() {
        assertTrue(FileSearch.matches("資料 2026.pdf", "資料"));
        assertTrue(FileSearch.matches("資料 2026.pdf", "2026 資料"));
        assertFalse(FileSearch.matches("資料 2026.pdf", "請求書"));
    }

    @Test
    void aParsedQueryCanBeReusedForEveryRow() {
        List<String> words = FileSearch.words("jpg 夏");
        assertTrue(FileSearch.matches("夏の写真.JPG", words));
        assertFalse(FileSearch.matches("冬のjpg.txt", words));
        assertFalse(FileSearch.matches("夏の写真.png", words));
    }
}
