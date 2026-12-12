/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package laevatain.action;

/** Application-defined context in which a shortcut can be active. */
public interface ActionScope {

    /** Source text for translation. */
    String label();

    /** Whether shortcuts in this scope can also be active in any other scope. */
    default boolean global() {
        return false;
    }
}
