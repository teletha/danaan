/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode.ui;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;

import org.junit.jupiter.api.Test;

import com.formdev.flatlaf.FlatLightLaf;

import laevatain.preference.Theme;

class OpenCodePanelTest {

    @Test
    void buildsWithoutConnectingToTheServer() throws Exception {
        javax.swing.LookAndFeel previous = UIManager.getLookAndFeel();
        try {
            SwingUtilities.invokeAndWait(() -> {
                try {
                    UIManager.setLookAndFeel(new FlatLightLaf());
                    Theme.install();
                    OpenCodePanel panel = new OpenCodePanel(() -> Path.of(System.getProperty("user.dir")));
                    try {
                        panel.setSize(1200, 800);
                        panel.doLayout();
                        panel.onUnreadChanged(unread -> {
                        });
                        panel.onHidden();
                        assertTrue(panel.getComponentCount() > 0);
                    } finally {
                        panel.close();
                    }
                } catch (Exception e) {
                    throw new AssertionError(e);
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
}
