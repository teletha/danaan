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

import kiss.Disposable;
import laevatain.util.Language;

/**
 * Translations for a value which is needed only at the moment of the call.
 * <p>
 * {@link kiss.I#translate(String, Object...)} keeps a live subscription to the language so the
 * returned variable can update later. Calling {@code get()} and dropping the variable leaves that
 * subscription behind on the global signal forever, which accumulates with repeated UI updates.
 * The text is resolved through the bundled resources and the subscription is released at once.
 * </p>
 */
public final class Translations {

    private Translations() {
    }

    /** Returns the translation for the current language without retaining a subscription. */
    public static String text(String source, Object... arguments) {
        Disposable scope = Disposable.empty();
        try {
            return Language.translate(scope, source, arguments).get();
        } finally {
            scope.dispose();
        }
    }
}
