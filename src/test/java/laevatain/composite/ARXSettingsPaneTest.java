/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.composite;

import static org.junit.jupiter.api.Assertions.*;

import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import org.junit.jupiter.api.Test;

import kiss.Variable;
import laevatain.composite.ARXSettingsPane.Row;
import laevatain.composite.ARXSettingsPane.Text;

class ARXSettingsPaneTest {

    @Test
    void queryKeepsMatchingRowsInOrderAndRemovesRedundantDividers() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXSettingsPane pane = new ARXSettingsPane();
            var section = pane.addSection("editor", text("Editor"), null, null);
            Row font = row("Font size", "Text size");
            Row autosave = row("Save interval", "Save a draft automatically");
            Row wrapping = row("Line wrapping", "Wrap lengthy text");
            var card = section.addCard(font, autosave, wrapping);

            pane.filter("  TEXT ");
            assertEquals("editor", pane.getSelected());
            assertTrue(card.isVisible());
            assertEquals(3, card.getComponentCount());
            assertSame(font, card.getComponent(0));
            assertSame(wrapping, card.getComponent(2));
            assertNull(autosave.getParent());

            pane.clearSearch();
            assertEquals(5, card.getComponentCount());
            assertSame(autosave, card.getComponent(2));
        });
    }

    @Test
    void searchingBySectionTitleShowsAllItsRows() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXSettingsPane pane = new ARXSettingsPane();
            var editor = pane.addSection("editor", text("Editor"), null, null);
            var display = pane.addSection("display", text("Display"), null, null);
            editor.addCard(row("Line wrapping", ""));
            var card = display.addCard(row("Font size", ""), row("Color scheme", ""));

            pane.filter("display");

            assertFalse(editor.isVisible());
            assertTrue(display.isVisible());
            assertTrue(card.isVisible());
            assertEquals(3, card.getComponentCount());
            assertEquals("display", pane.getSelected());
        });
    }

    @Test
    void changingTheQueryRefreshesEveryCardAndKeepsItsCompanionBlock() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXSettingsPane pane = new ARXSettingsPane();
            var section = pane.addSection("editor", text("Editor"), null, null);
            var first = section.addCard(row("Font size", ""));
            var second = section.addCard(row("Line wrapping", ""));
            var preview = section.addContent(new JPanel(), "preview");

            pane.filter("wrapping");
            assertFalse(first.isVisible());
            assertTrue(second.isVisible());
            assertTrue(preview.isVisible());

            pane.filter("font");
            assertTrue(first.isVisible());
            assertFalse(second.isVisible());
            assertTrue(preview.isVisible());

            pane.filter("preview");
            assertFalse(first.isVisible());
            assertFalse(second.isVisible());
            assertTrue(preview.isVisible());
        });
    }

    @Test
    void noMatchesHideSectionsAndAnEmptyQueryRestoresThem() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            ARXSettingsPane pane = new ARXSettingsPane();
            var editor = pane.addSection("editor", text("Editor"), null, null);
            var display = pane.addSection("display", text("Display"), null, null);
            editor.addCard(row("Save interval", ""));
            display.addCard(row("Color scheme", ""));

            pane.filter("no such setting");
            assertFalse(editor.isVisible());
            assertFalse(display.isVisible());

            pane.filter(null);
            assertTrue(editor.isVisible());
            assertTrue(display.isVisible());
            assertEquals("editor", pane.getSelected());
        });
    }

    @Test
    void searchTracksTranslatedCaptionsAndExplicitKeywords() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            Variable<String> caption = Variable.of("Color scheme");
            Row row = ARXSettingsPane.row(new Text("Color scheme", caption), "Application appearance", new JPanel())
                    .keywords("palette");

            caption.set("配色");
            assertEquals("配色", row.caption());
            assertTrue(row.matches("配色"));
            assertTrue(row.matches("appearance"));
            assertTrue(row.matches("PALETTE"));
            assertFalse(row.matches("shortcuts"));
        });
    }

    private static Text text(String text) {
        return new Text(text, Variable.of(text));
    }

    private static Row row(String caption, String description) {
        return ARXSettingsPane.row(caption, description, new JPanel());
    }
}
