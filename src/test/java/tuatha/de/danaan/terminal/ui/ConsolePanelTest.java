/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at:
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal.ui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.lang.reflect.Field;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.setting.ConsoleSettings;
import tuatha.de.danaan.terminal.ui.ConsolePanel;

class ConsolePanelTest {

    @Test
    void flushDoesNotEraseSavedTabsBeforeTheyAreRestored() throws Exception {
        ConsoleSettings settings = ConsoleSettings.get();
        String originalTabs = settings.tabs.get();
        boolean originalInitialized = settings.initialized.get();
        String saved = Path.of("D", "saved") + "\tfalse\t\n";
        try {
            settings.tabs.set(saved);
            settings.initialized.set(true);
            com.formdev.flatlaf.FlatLightLaf.setup();
            laevatain.preference.Theme.install();

            ConsolePanel panel = new ConsolePanel(() -> Path.of(System.getProperty("user.home")));
            Field restored = ConsolePanel.class.getDeclaredField("restored");
            restored.setAccessible(true);
            restored.setBoolean(panel, false);

            panel.flushState();

            assertEquals(saved, settings.tabs.get());
        } finally {
            settings.tabs.set(originalTabs);
            settings.initialized.set(originalInitialized);
        }
    }
}
