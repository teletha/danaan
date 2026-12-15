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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * <p>
 * The rule behind the file list's search box: it narrows what is already listed, so it never loads
 * another folder and never reaches outside the current listing.
 * </p>
 * <p>
 * A query is split on whitespace into lowercase words, and every word must appear somewhere in the
 * name. That makes {@code "2026 report"} find {@code report-2026.pdf}, while typing fragments in any
 * order still works. An empty query matches everything.
 * </p>
 */
final class FileSearch {

    /** Parses a query into the words which must all be present. */
    static List<String> words(String query) {
        if (query == null || query.isBlank()) {
            return List.of();
        }
        List<String> words = new ArrayList();
        for (String word : query.trim().split("\\s+")) {
            if (!word.isEmpty()) {
                words.add(word.toLowerCase(Locale.ROOT));
            }
        }

        return List.copyOf(words);
    }

    /** Whether a name answers the whole query. */
    static boolean matches(String name, String query) {
        return matches(name, words(query));
    }

    /** Whether a name contains every word, for a query which was already parsed. */
    static boolean matches(String name, List<String> words) {
        if (words.isEmpty()) {
            return true;
        }
        if (name == null) {
            return false;
        }
        String lower = name.toLowerCase(Locale.ROOT);
        for (String word : words) {
            if (!lower.contains(word)) {
                return false;
            }
        }

        return true;
    }

    private FileSearch() {
    }
}
