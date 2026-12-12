/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.file;

import java.awt.GraphicsEnvironment;
import java.io.IOException;

/** Windows projection modes used by the home panel and launcher. */
public enum WindowsDisplayMode {
    EXTERNAL("/external"),
    EXTEND("/extend");

    private final String argument;

    WindowsDisplayMode(String argument) {
        this.argument = argument;
    }

    public String[] command() {
        return new String[] {"DisplaySwitch.exe", argument};
    }

    /** Switches to the other mode based on the desktop layout at the time of the request. */
    public static void toggle() throws IOException {
        int screens = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices().length;
        new ProcessBuilder(toggleTarget(screens).command()).start();
    }

    static WindowsDisplayMode toggleTarget(int screens) {
        return screens > 1 ? EXTERNAL : EXTEND;
    }
}
