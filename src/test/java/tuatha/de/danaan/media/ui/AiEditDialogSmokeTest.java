/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import javax.swing.JRootPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import laevatain.component.ARXDialog;
import laevatain.preference.Theme;
import tuatha.de.danaan.media.Photo;

class AiEditDialogSmokeTest {

    @Test
    void opensWithoutException() throws Exception {
        javax.swing.LookAndFeel previous = UIManager.getLookAndFeel();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(new FlatLightLaf());
                    Theme.install();
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
                JRootPane root = new JRootPane();
                root.setSize(900, 700);
                root.doLayout();
                ARXDialog dialog = AiEditDialog.show(root.getContentPane(), photo(), null, path -> {
                });
                try {
                    assertTrue(dialog.isShowing());
                } finally {
                    dialog.closeImmediately();
                }
            });
        } finally {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(previous);
                } catch (Exception e) {
                    throw new AssertionError(e);
                }
            });
        }
    }

    private static Photo photo() {
        return new Photo(1, 1, "C:\\Pictures", Path.of("C:\\Pictures", "photo.jpg"), "photo.jpg", "jpg", 4096, 0, 640, 480, 0,
                null, null, null, null, null, null, null, 1, false, 0, null, 0, null, null, null, 0);
    }
}
