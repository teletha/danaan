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
import tuatha.de.danaan.file.FileTransfer;

/** Choices remembered between visits to the copy/move dialog. */
public class TransferSettings extends Preferences {

    /** The remembered conflict behavior, stored by enum name. */
    public final Preference<String> conflict = initialize(FileTransfer.Conflict.REPLACE.name());

    public static TransferSettings get() {
        return Preferences.of(TransferSettings.class);
    }

    /** The remembered conflict behavior, defaulting to overwrite when unset or unreadable. */
    public static FileTransfer.Conflict conflict() {
        try {
            return FileTransfer.Conflict.valueOf(get().conflict.get());
        } catch (RuntimeException e) {
            return FileTransfer.Conflict.REPLACE;
        }
    }

    /** Records the conflict behavior for the next visit. */
    public static void conflict(FileTransfer.Conflict behavior) {
        if (behavior != null) {
            get().conflict.set(behavior.name());
        }
    }
}
