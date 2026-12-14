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

import tuatha.de.danaan.action.ActionId;
import tuatha.de.danaan.media.Photo;

/**
 * Receives changes made while a viewer is open.
 */
public interface ViewerListener {

    /** Dispatches an application-wide action while the viewer owns keyboard focus. */
    default void onApplicationAction(ActionId action) {
    }

    /**
     * Called when the viewer asks to delete the photo on screen.
     *
     * @param photo the displayed photo
     */
    default void onDelete(Photo photo) {
    }

    /**
     * Called when the viewer asks for an AI edit of the photo on screen.
     *
     * @param photo the displayed photo
     */
    default void onAiEdit(Photo photo) {
    }

    /**
     * Called when a photo's favorite flag changes.
     *
     * @param photo the updated photo
     * @param favorite the new state
     */
    void onFavorite(Photo photo, boolean favorite);

    /**
     * Called when the viewer closes, with the photo that was on screen last.
     *
     * @param photo the last viewed photo
     */
    default void onClose(Photo photo) {
    }

    /**
     * Returns where a video was last left, in milliseconds. Called off the UI thread.
     *
     * @param photoId the video's catalog id
     * @return the saved position
     */
    default long playbackPosition(long photoId) {
        return 0;
    }

    /**
     * Stores the last playback position, in milliseconds. Called off the UI thread.
     *
     * @param photoId the video's catalog id
     * @param millis the position
     */
    default void onPlaybackPosition(long photoId, long millis) {
    }
}
