/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.setting;

import java.awt.Font;

import laevatain.preference.Preferences;
import laevatain.preference.Theme;

/** The file manager's display settings, separate from the general application theme. */
public final class FileListSettings extends Preferences {

    public final IntPreference fileListFontSize = initialize(12).requireBetween(8, 28)
            .label("File list font size")
            .description("Size of the file manager's list text, independent of the general font size.")
            .keywords("file", "list", "font", "size");

    public final IntPreference fileListRowHeight = initialize(30).requireBetween(20, 80)
            .label("File list row height")
            .description("Height of one file manager list row, scaled with the base font size.")
            .keywords("file", "list", "row", "height");

    public static FileListSettings get() {
        return Preferences.of(FileListSettings.class);
    }

    public Font listFont() {
        return Theme.font(Font.PLAIN, fileListFontSize.get());
    }

    public int scaledRowHeight() {
        return Math.max(16, Theme.scale(fileListRowHeight.get()));
    }
}
