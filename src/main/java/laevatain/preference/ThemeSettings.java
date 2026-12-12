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

/** Persisted appearance values, read by {@link Theme}. */
public class ThemeSettings extends Preferences {

    public final Preference<String> theme = initialize("light");

    public final Preference<Boolean> dark = initialize(false);

    /** Empty means the automatically detected face should be used. */
    public final Preference<String> fontFamily = initialize("");

    public final IntPreference fontSize = initialize(13).requireBetween(8, 28)
            .label("Font size")
            .description("Base size in points; every other component font scales from it.")
            .keywords("font", "size", "points", "typeface");

    public final IntPreference fileListFontSize = initialize(12).requireBetween(8, 28)
            .label("File list font size")
            .description("Size of the file manager's list text, independent of the general font size.")
            .keywords("file", "list", "font", "size");

    public final IntPreference fileListRowHeight = initialize(30).requireBetween(20, 80)
            .label("File list row height")
            .description("Height of one file manager list row, scaled with the base font size.")
            .keywords("file", "list", "row", "height");

    ThemeSettings() {
        observe().to(event -> Theme.applySettings(this));
    }

    public static ThemeSettings get() {
        return Preferences.of(ThemeSettings.class);
    }
}
