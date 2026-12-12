/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.preference;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.Font;
import java.awt.Insets;

import javax.swing.UIManager;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class ThemeTest {

    private final Object previous = UIManager.get(Theme.Key.BUTTON_PADDING);

    @AfterEach
    void restorePadding() {
        UIManager.put(Theme.Key.BUTTON_PADDING, previous);
    }

    @Test
    void buttonHeightFollowsThemePadding() {
        Font font = new Font(Font.DIALOG, Font.PLAIN, 13);
        UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(6, 6, 6, 6));
        int base = Theme.buttonHeight(font);

        UIManager.put(Theme.Key.BUTTON_PADDING, new Insets(10, 6, 10, 6));
        assertEquals(base + 8, Theme.buttonHeight(font));
    }
}
