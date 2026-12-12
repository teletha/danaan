/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.action;

/** The settings and help section an action belongs to. */
public enum ActionCategory {
    APPLICATION("Application"),
    NAVIGATION("Navigation"),
    FILE("Files"),
    LIBRARY("Photo library"),
    VIEWER("Full-screen viewer");

    private final String label;

    ActionCategory(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
