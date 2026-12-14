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

/**
 * How the text-driven AI edit reaches the model.
 * <p>
 * The edit runs through the OpenCode command line: the instruction, a scratch copy of the photo
 * and the output path are handed to an agent, which does the pixel work with its own tools. The
 * original file is never touched.
 * </p>
 */
public class AiEditSettings extends Preferences {

    /** The executable which starts OpenCode, optionally with fixed arguments. */
    public final Preference<String> command = initialize("opencode")
            .label("OpenCode command")
            .description("The executable used for AI edits, e.g. opencode or a full path to it.")
            .keywords("ai", "edit", "opencode", "command", "executable");

    /** The model passed to OpenCode; empty keeps OpenCode's own default. */
    public final Preference<String> model = initialize("")
            .label("Model")
            .description("The model passed to OpenCode, e.g. provider/model. Empty uses the default model.")
            .keywords("ai", "edit", "opencode", "model");

    /** How long one edit may run before the process is stopped. */
    public final IntPreference timeoutMinutes = initialize(10).requireBetween(1, 120)
            .label("Timeout (minutes)")
            .description("How long one AI edit may run before it is stopped.")
            .keywords("ai", "edit", "timeout", "minutes");

    /** Returns the shared, restored settings instance. */
    public static AiEditSettings get() {
        return Preferences.of(AiEditSettings.class);
    }
}
