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

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.file.FileTransfer.Conflict;

class TransferSettingsTest {

    @Test
    void conflictBehaviorIsRemembered() {
        String previous = TransferSettings.get().conflict.get();
        try {
            TransferSettings.conflict(Conflict.SKIP);
            assertEquals(Conflict.SKIP, TransferSettings.conflict());

            TransferSettings.conflict(Conflict.RENAME);
            assertEquals(Conflict.RENAME, TransferSettings.conflict());

            TransferSettings.get().conflict.set("bogus");
            assertEquals(Conflict.REPLACE, TransferSettings.conflict());
        } finally {
            TransferSettings.get().conflict.set(previous);
        }
    }
}
