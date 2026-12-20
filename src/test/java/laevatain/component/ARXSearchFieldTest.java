/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.component;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.swing.SwingUtilities;
import javax.swing.text.BadLocationException;
import javax.swing.text.SimpleAttributeSet;
import javax.swing.text.StyleConstants;

import org.junit.jupiter.api.Test;

class ARXSearchFieldTest {

    @Test
    void debouncesRapidEditsAndReportsOnlyTheLatestTrimmedQuery() throws Exception {
        CountDownLatch fired = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        List<String> received = new CopyOnWriteArrayList<>();
        ARXSearchField[] field = new ARXSearchField[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                field[0] = new ARXSearchField("Search", null, 60).onQueryChanged(query -> {
                    received.add(query);
                    calls.incrementAndGet();
                    fired.countDown();
                }).text("  fir st  ").text(" \tsecond  ");
            });
            assertTrue(fired.await(5, TimeUnit.SECONDS), "the debounced search callback did not fire");

            SwingUtilities.invokeAndWait(() -> {
                assertEquals(1, calls.get());
                assertEquals(List.of("second"), received);
                assertEquals("second", field[0].query());
                assertEquals(" \tsecond  ", field[0].getText());

                field[0].text(" \t ");
                assertEquals("", field[0].query());
                assertEquals(" \t ", field[0].getText());
                field[0].removeNotify();
                field[0] = null;
            });
        } finally {
            if (field[0] != null) {
                ARXSearchField pending = field[0];
                SwingUtilities.invokeAndWait(pending::removeNotify);
            }
        }
    }

    @Test
    void mixedKanaAndRomajiCompositionHoldsSearchUntilCompositionEnds() throws Exception {
        CountDownLatch fired = new CountDownLatch(1);
        AtomicInteger calls = new AtomicInteger();
        List<String> received = new CopyOnWriteArrayList<>();
        SimpleAttributeSet composed = composedText();
        ARXSearchField[] field = new ARXSearchField[1];
        try {
            SwingUtilities.invokeAndWait(() -> {
                field[0] = new ARXSearchField("Search", null, 40).onQueryChanged(query -> {
                    received.add(query);
                    calls.incrementAndGet();
                    fired.countDown();
                });
                insert(field[0], "ばｒ", composed);
            });
            assertFalse(fired.await(300, TimeUnit.MILLISECONDS), "mixed kana and romaji must be held back");

            SwingUtilities.invokeAndWait(() -> replace(field[0], "ば", null));
            assertTrue(fired.await(5, TimeUnit.SECONDS), "the resolved kana term should search");

            SwingUtilities.invokeAndWait(() -> {
                assertEquals(1, calls.get());
                assertEquals(List.of("ば"), received);
                assertEquals("ば", field[0].query());
                field[0].removeNotify();
                field[0] = null;
            });
        } finally {
            if (field[0] != null) {
                ARXSearchField pending = field[0];
                SwingUtilities.invokeAndWait(pending::removeNotify);
            }
        }
    }

    @Test
    void kanaAndLatinWordsSearchImmediatelyButASingleLatinCharacterWaits() throws Exception {
        CountDownLatch latinCharacterFired = new CountDownLatch(1);
        CountDownLatch kanaFired = new CountDownLatch(1);
        CountDownLatch latinWordFired = new CountDownLatch(1);
        List<String> received = new CopyOnWriteArrayList<>();
        SimpleAttributeSet composed = composedText();
        ARXSearchField[] fields = new ARXSearchField[3];
        try {
            SwingUtilities.invokeAndWait(() -> {
                fields[0] = new ARXSearchField("Search", null, 30).onQueryChanged(query -> {
                    received.add("char:" + query);
                    latinCharacterFired.countDown();
                });
                fields[1] = new ARXSearchField("Search", null, 30).onQueryChanged(query -> {
                    received.add("kana:" + query);
                    kanaFired.countDown();
                });
                fields[2] = new ARXSearchField("Search", null, 30).onQueryChanged(query -> {
                    received.add("word:" + query);
                    latinWordFired.countDown();
                });
                insert(fields[0], "ｂ", composed);
                insert(fields[1], "ば", composed);
                insert(fields[2], "MID", composed);
            });

            assertFalse(latinCharacterFired.await(250, TimeUnit.MILLISECONDS),
                    "a single romaji character should wait for the rest of the word");
            assertTrue(kanaFired.await(5, TimeUnit.SECONDS), "kana alone should search");
            assertTrue(latinWordFired.await(5, TimeUnit.SECONDS), "a complete latin word should search");

            SwingUtilities.invokeAndWait(() -> replace(fields[0], "mid", null));
            assertTrue(latinCharacterFired.await(5, TimeUnit.SECONDS), "the resolved latin text should search");

            assertEquals(3, received.size());
            assertTrue(received.containsAll(List.of("kana:ば", "word:MID", "char:mid")), received.toString());
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                for (ARXSearchField field : fields) {
                    if (field != null) {
                        field.removeNotify();
                    }
                }
            });
        }
    }

    @Test
    void removeNotifyStopsAPendingDebouncedSearch() throws Exception {
        CountDownLatch fired = new CountDownLatch(1);
        ARXSearchField[] field = new ARXSearchField[1];
        SwingUtilities.invokeAndWait(() -> {
            field[0] = new ARXSearchField("Search", null, 80).onQueryChanged(query -> fired.countDown()).text("pending");
            field[0].removeNotify();
        });

        assertFalse(fired.await(400, TimeUnit.MILLISECONDS), "a removed search field should not report its pending text");
        assertEquals(1, fired.getCount());
    }

    private static SimpleAttributeSet composedText() {
        SimpleAttributeSet attributes = new SimpleAttributeSet();
        attributes.addAttribute(StyleConstants.ComposedTextAttribute, new Object());
        return attributes;
    }

    private static void insert(ARXSearchField field, String text, SimpleAttributeSet attributes) {
        try {
            field.getDocument().insertString(0, text, attributes);
        } catch (BadLocationException e) {
            throw new AssertionError(e);
        }
    }

    private static void replace(ARXSearchField field, String text, SimpleAttributeSet attributes) {
        try {
            field.getDocument().remove(0, field.getDocument().getLength());
            field.getDocument().insertString(0, text, attributes);
        } catch (BadLocationException e) {
            throw new AssertionError(e);
        }
    }
}
