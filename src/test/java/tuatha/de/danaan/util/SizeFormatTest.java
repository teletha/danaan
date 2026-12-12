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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.setting.FileSettings;
import tuatha.de.danaan.setting.FileSettings.SizeUnit;
import tuatha.de.danaan.util.SizeFormat;

class SizeFormatTest {

    @Test
    void stepsAtTheConfiguredUnit() {
        FileSettings settings = FileSettings.get();
        SizeUnit original = settings.sizeUnit.get();
        try {
            settings.sizeUnit.set(SizeUnit.BINARY);
            assertEquals("1000 B", SizeFormat.format(1000));
            assertEquals("1 KB", SizeFormat.format(1024));
            assertEquals("977 KB", SizeFormat.format(1_000_000));
            assertEquals("1.0 MB", SizeFormat.format(1024L * 1024));

            settings.sizeUnit.set(SizeUnit.DECIMAL);
            assertEquals("999 B", SizeFormat.format(999));
            assertEquals("1 KB", SizeFormat.format(1000));
            assertEquals("1.0 MB", SizeFormat.format(1_000_000));
            assertEquals("1.00 GB", SizeFormat.format(1_000_000_000L));
        } finally {
            settings.sizeUnit.set(original);
        }
    }
}
