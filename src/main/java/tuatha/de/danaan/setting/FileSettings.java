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

import laevatain.preference.Labeled;
import laevatain.preference.Preferences;

/** File manager preferences shared by the settings page and the browser. */
public class FileSettings extends Preferences {

    /** Whether size units step up at 1024 (binary) or 1000 (decimal). */
    public enum SizeUnit implements Labeled {
        BINARY("1024 (binary)"), DECIMAL("1000 (decimal)");

        private final String label;

        SizeUnit(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    public final Preference<Boolean> hideHidden = initialize(true)
            .label("Hide hidden files")
            .description("Exclude items with the hidden attribute from the file list.")
            .keywords("hidden", "files", "folders", "filter", "file manager");

    public final Preference<SizeUnit> sizeUnit = initialize(SizeUnit.BINARY)
            .label("File size units")
            .description("Choose whether file sizes step up at 1024 (binary) or 1000 (decimal).")
            .keywords("size", "file size", "units", "1024", "1000", "kb", "mb", "gb");

    /** How home screen buttons and folders or archives are opened. */
    public enum ClickActivation implements Labeled {
        DOUBLE("Double-click"), SINGLE("Single-click");

        private final String label;

        ClickActivation(String label) {
            this.label = label;
        }

        @Override
        public String label() {
            return label;
        }
    }

    public final Preference<ClickActivation> clickActivation = initialize(ClickActivation.DOUBLE)
            .label("Home and folder opening")
            .description("Choose whether home screen buttons and folders or archives open with a single click or a double-click.")
            .keywords("click", "single", "double", "home", "folder", "archive", "open");

    public static FileSettings get() {
        return Preferences.of(FileSettings.class);
    }

    /** The number of mouse clicks required to open home buttons and folder or archive entries. */
    public static int openClickCount() {
        return get().clickActivation.get() == ClickActivation.SINGLE ? 1 : 2;
    }

    /** Whether hidden files and folders are left out of the file list. */
    public static boolean hideHidden() {
        return get().hideHidden.get();
    }

    public static void hideHidden(boolean enabled) {
        get().hideHidden.set(enabled);
    }

    /** The size unit used by every byte-count label. */
    public static SizeUnit sizeUnit() {
        return get().sizeUnit.get();
    }
}
