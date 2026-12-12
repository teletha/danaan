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

import laevatain.preference.Preferences;

/**
 * The user's preference for the position from which a video's catalog thumbnail is taken.
 * <p>
 * The value is a number of seconds from the start of the clip. Zero keeps the very first frame;
 * any other value is clamped to the middle of shorter clips so the thumbnail never lands in the
 * closing credits.
 * </p>
 */
public class VideoThumbnailSettings extends Preferences {

    /** The thumbnail position used when the user has not chosen one: three minutes in. */
    public static final int DEFAULT_SECONDS = 180;

    /** The earliest position; zero asks for the first frame without seeking. */
    public static final int MIN_SECONDS = 0;

    /** The latest position the settings control offers. */
    public static final int MAX_SECONDS = 3600;

    public final IntPreference thumbnailSeconds = initialize(DEFAULT_SECONDS).requireBetween(MIN_SECONDS, MAX_SECONDS)
            .label("Video thumbnail position")
            .description("Seconds into a video where its thumbnail is taken; 0 keeps the first frame.")
            .keywords("video", "thumbnail", "seconds", "frame", "position");

    public static VideoThumbnailSettings get() {
        return Preferences.of(VideoThumbnailSettings.class);
    }

    /** Returns the configured position, clamped to the supported range. */
    public static int thumbnailSeconds() {
        return get().thumbnailSeconds.get();
    }

    /** Remembers the configured position for this and future sessions. */
    public static void thumbnailSeconds(int seconds) {
        get().thumbnailSeconds.set(seconds);
    }
}
