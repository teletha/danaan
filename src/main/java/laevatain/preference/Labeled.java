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

/**
 * An enum whose constants carry an English caption for display. UI components pass that caption to
 * {@code I.translate(...)}, so the visible wording follows the active language instead of exposing
 * the raw {@code name()}.
 */
public interface Labeled {

    /** The untranslated caption, e.g. {@code "Bottom right"}. */
    String label();
}
