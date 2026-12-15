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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;

import org.junit.jupiter.api.Test;

import tuatha.de.danaan.mpv.Mpv;

class VideoViewerTest {

    @Test
    void asksMpvForTheJapaneseSoundtrack() {
        Map<String, String> options = VideoViewer.playerOptions();

        // With config disabled nothing else could set this, and mpv would take the first audio
        // stream, which on a broadcast recording is frequently the secondary language.
        assertEquals("jpn,ja", options.get("alang"));
        assertEquals("no", options.get("config"));
        assertEquals("yes", options.get("keep-open"));
    }

    @Test
    void jumpMessagesAccumulateTheConsecutiveTotal() {
        assertEquals("10秒戻る", VideoViewer.jumpMessage(-10));
        assertEquals("20秒戻る", VideoViewer.jumpMessage(-20));
        assertEquals("30秒進む", VideoViewer.jumpMessage(30));
    }

    @Test
    void jumpsChainOnlyInTheSameDirectionAndWithinTheWindow() {
        long start = 1_000_000_000L;
        double first = VideoViewer.jumpTotal(-10, 0, start, 0);
        assertEquals(-10, first);
        double second = VideoViewer.jumpTotal(-10, first, start + 500_000_000L, start);
        assertEquals(-20, second);
        double third = VideoViewer.jumpTotal(-10, second, start + 1_000_000_000L, start + 500_000_000L);
        assertEquals(-30, third);

        // A reverse jump starts a new chain instead of adding to the previous one.
        assertEquals(10, VideoViewer.jumpTotal(10, third, start + 1_100_000_000L, start + 1_000_000_000L));
        // So does a pause longer than the chain window.
        assertEquals(-10, VideoViewer.jumpTotal(-10, third, start + 3_500_000_000L, start + 1_000_000_000L));
    }

    @Test
    void audioTracksAreNamedByLanguageWithAnOptionalTitle() {
        assertEquals("日本語", VideoViewer.audioLabel(new Mpv.Track(2, "audio", "jpn", null, true)));
        assertEquals("日本語", VideoViewer.audioLabel(new Mpv.Track(2, "audio", "ja", " ", false)));
        assertEquals("英語", VideoViewer.audioLabel(new Mpv.Track(1, "audio", "eng", null, false)));
        assertEquals("英語 — 副音声", VideoViewer.audioLabel(new Mpv.Track(1, "audio", "eng", " 副音声 ", false)));
        assertEquals("音声 3", VideoViewer.audioLabel(new Mpv.Track(3, "audio", null, null, false)));
        assertEquals("FRA", VideoViewer.audioLabel(new Mpv.Track(4, "audio", "fra", null, false)));
    }
}
