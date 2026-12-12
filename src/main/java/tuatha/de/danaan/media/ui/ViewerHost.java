/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.ui;

/**
 * The services a media view borrows from its window: navigation, transient messages and the
 * listener which stores playback positions.
 */
interface ViewerHost {

    /**
     * Moves the viewer to another photo in its navigation set.
     *
     * @param delta the signed offset
     */
    void move(int delta);

    /**
     * Shows a short message in the middle of the viewer.
     *
     * @param text the message
     */
    void toast(String text);

    /** Reveals the controls after a pointer gesture or a state change. */
    void showOverlay();

    /** Reports whether the pointer is resting on a control, which keeps the overlay visible. */
    void hoveringControls(boolean hovering);

    /** Tells the window that the first frame is ready and it may reveal itself. */
    void ready();

    /** Moves the viewer to the next display, remembering it for the next playback. */
    void switchDisplay();

    /**
     * Returns the listener which persists viewer state.
     *
     * @return the listener
     */
    ViewerListener listener();
}
