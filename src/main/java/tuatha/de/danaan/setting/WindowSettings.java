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

import laevatain.preference.Preferences;

/** Window layout and view state shared by the library pane and the file manager. */
public class WindowSettings extends Preferences {

    public final IntPreference sidebarDivider = initialize(246);

    public final Preference<Boolean> uiInspectorEnabled = initialize(false)
            .label("UI inspector")
            .description("Whether Ctrl+Shift+X may toggle the development UI inspectors.")
            .keywords("inspector", "debug", "development", "ui");

    public final Preference<String> sortOrder = initialize("NAME");

    public final Preference<String> selectedFolder = initialize("");

    /** Identifier of the display the video viewer was last shown on; empty means the owner's. */
    public final Preference<String> videoDisplay = initialize("");

    public final Preference<String> viewMode = initialize("");

    public final Preference<Boolean> videosOnly = initialize(false);

    public final Preference<Boolean> inspectorVisible = initialize(true);

    public final Preference<Boolean> scanOnStartup = initialize(false);

    public final Preference<Boolean> scanSweep = initialize(false);

    public final IntPreference thumbSize = initialize(170);

    public final IntPreference windowX = initialize(Integer.MIN_VALUE);

    public final IntPreference windowY = initialize(Integer.MIN_VALUE);

    public final IntPreference windowWidth = initialize(1420);

    public final IntPreference windowHeight = initialize(880);

    public final Preference<Boolean> windowMaximized = initialize(false);

    public static WindowSettings get() {
        return Preferences.of(WindowSettings.class);
    }

    /** Width of the library sidebar, reused as the file manager's folder list width. */
    public static int sidebarDivider() {
        return get().sidebarDivider.get();
    }

    public static void sidebarDivider(int width) {
        get().sidebarDivider.set(width);
    }

    /** Whether Ctrl+Shift+X may toggle the development UI inspectors. */
    public static boolean uiInspectorEnabled() {
        return get().uiInspectorEnabled.get();
    }

    public static void uiInspectorEnabled(boolean enabled) {
        get().uiInspectorEnabled.set(enabled);
    }
}
