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

import laevatain.action.ActionScope;

/** A place where an action can be invoked and its shortcut can be active. */
public enum ActionSurface implements ActionScope {
    APPLICATION("Application"),
    FILE_MANAGER("File manager"),
    LIBRARY("Photo grid"),
    LIBRARY_FOLDER_LIST("Library folders"),
    LIBRARY_TAG_MANAGER("Tag manager"),
    LIBRARY_INSPECTOR("Photo inspector"),
    VIEWER("Full-screen viewer");

    private final String label;

    ActionSurface(String label) {
        this.label = label;
    }

    @Override
    public String label() {
        return label;
    }

    @Override
    public boolean global() {
        return this == APPLICATION;
    }
}
