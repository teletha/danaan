/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License").
 * You may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.sync.ui;

import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.awt.Component;
import java.awt.Container;
import java.awt.Insets;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;

import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import com.formdev.flatlaf.FlatLightLaf;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import kiss.I;
import laevatain.preference.Theme;
import tuatha.de.danaan.sync.GitSyncService.RemoteBranch;
import tuatha.de.danaan.sync.GitSyncService.RepositoryStatus;
import tuatha.de.danaan.sync.ui.GitRepositoryDetails;

class GitRepositoryDetailsTest {

    private javax.swing.LookAndFeel previous;

    private Object previousPadding;

    @BeforeEach
    void installLookAndFeel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            previous = UIManager.getLookAndFeel();
            previousPadding = UIManager.get(Theme.Key.BUTTON_PADDING);
            FlatLightLaf.setup();
            UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(6, 12, 6, 12));
        });
    }

    @AfterEach
    void restoreLookAndFeel() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            UIManager.put(Theme.Key.BUTTON_PADDING, previousPadding);
            try {
                UIManager.setLookAndFeel(previous);
            } catch (Exception ignored) {
                // Keep the test environment as it was found.
            }
        });
    }

    @Test
    void listsModifiedAndUntrackedFilesInTheOverview() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GitRepositoryDetails details = new GitRepositoryDetails(() -> {}, (path, side) -> {
            });
            details.showRepository(status(Set.of("src/main/App.java"), Set.of("notes.md")), false, false);

            assertNotNull(label(details, "src/main/App.java"));
            assertNotNull(label(details, "notes.md"));
            assertNotNull(label(details, "M"));
            assertNotNull(label(details, "U"));
            assertNotNull(label(details, I.translate("Changed files ({0})", 2).get()));
        });
    }

    @Test
    void reportsACleanWorkingTree() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            GitRepositoryDetails details = new GitRepositoryDetails(() -> {}, (path, side) -> {
            });
            details.showRepository(status(Set.of(), Set.of()), false, false);

            assertNotNull(label(details, I.translate("No local changes.").get()));
            assertNotNull(label(details, I.translate("Changed files ({0})", 0).get()));
        });
    }

    private static RepositoryStatus status(Set<String> changed, Set<String> untracked) {
        return new RepositoryStatus(Path.of("repository"), "main", "abc123", 1, 0, changed, untracked,
                new RemoteBranch("origin", "refs/heads/main"), List.of("origin"), changed.isEmpty() && untracked.isEmpty(),
                true, "SAFE", null);
    }

    private static JLabel label(Container parent, String text) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JLabel label && text.equals(label.getText())) {
                return label;
            }
            if (child instanceof Container container) {
                JLabel match = label(container, text);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }
}
