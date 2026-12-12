/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.util;

import java.util.Locale;

import tuatha.de.danaan.setting.FileSettings;

/** Formats byte counts with the unit step chosen in the file settings. */
public final class SizeFormat {

    private SizeFormat() {
    }

    /**
     * Returns a compact size label.
     *
     * @param bytes a byte count
     * @return for example "1.2 MB" or "1.0 MB" depending on the configured unit step
     */
    public static String format(long bytes) {
        long step = FileSettings.sizeUnit() == FileSettings.SizeUnit.DECIMAL ? 1000L : 1024L;
        if (bytes < step) {
            return bytes + " B";
        }
        if (bytes < step * step) {
            return String.format(Locale.ROOT, "%.0f KB", bytes / (double) step);
        }
        if (bytes < step * step * step) {
            return String.format(Locale.ROOT, "%.1f MB", bytes / (double) (step * step));
        }
        return String.format(Locale.ROOT, "%.2f GB", bytes / (double) (step * step * step));
    }
}
