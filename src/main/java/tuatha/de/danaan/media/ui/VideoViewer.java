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

import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import javax.swing.JComponent;
import javax.swing.JPopupMenu;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

import laevatain.component.ARXContextMenu;
import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.mpv.Mpv;
import tuatha.de.danaan.mpv.MpvNative;

/**
 * The video side of {@link ViewerWindow}: owns the libmpv instance, feeds the lightweight
 * {@link VideoSurface}, and wires {@link VideoControls} to playback.
 * <p>
 * The player is created and loaded off the UI thread. The first visible frame is the saved
 * position because the file is seeked while still paused, and playback starts afterwards.
 * </p>
 */
final class VideoViewer implements ViewerContent {

    /** Jumps in the same direction within this window extend the current status message. */
    private static final long JUMP_CHAIN_NANOS = 2_000_000_000L;

    private final ViewerHost host;

    private final VideoSurface surface = new VideoSurface();

    private final VideoControls controls;

    private final ExecutorService loader = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "danaan-video-viewer");
        thread.setDaemon(true);
        return thread;
    });

    /** Position saves outlive the decode queue so closing the viewer cannot drop the last one. */
    private final ExecutorService saves = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "danaan-video-save");
        thread.setDaemon(true);
        return thread;
    });

    /** Seek previews use a separate low-priority player. */
    private final ExecutorService prefetcher = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "danaan-video-prefetch");
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.setDaemon(true);
        return thread;
    });

    private final Map<Long, BufferedImage> previewCache = new HashMap<>();

    private Future<?> previewTask;

    private final Timer progress = new Timer(16, event -> updateProgress());

    private Mpv player;

    /** Identifies the video whose position is being played, not the photo currently on screen. */
    private long playingPhotoId = -1;

    private List<Mpv.Chapter> chapters = List.of();

    private long lastScrubNanos;

    /** Running total of a chain of same-direction jumps, used only for the status message. */
    private double jumpSeconds;

    /** When the last jump happened, so a pause or a direction change starts a new chain. */
    private long lastJumpNanos;

    private long generation;

    private boolean closed;

    /** Whether a player is attached and the transport strip may be shown. */
    private volatile boolean ready;

    VideoViewer(ViewerHost host) {
        this.host = host;
        this.controls = new VideoControls(new Actions());
        surface.addMouseListener(new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    showTrackMenu(event);
                }
            }

            @Override
            public void mouseReleased(MouseEvent event) {
                if (event.isPopupTrigger()) {
                    showTrackMenu(event);
                }
            }
        });
    }

    @Override
    public JComponent component() {
        return surface;
    }

    @Override
    public JComponent controls() {
        return controls;
    }

    /**
     * Whether a video is loaded and its transport strip is usable.
     *
     * @return true once the first video of the current view is playing
     */
    boolean ready() {
        return ready;
    }

    @Override
    public boolean video() {
        return true;
    }

    @Override
    public boolean paused() {
        Mpv current = player;
        if (current == null) {
            return false;
        }
        try {
            return "yes".equals(current.property("pause"));
        } catch (RuntimeException e) {
            return false;
        }
    }

    @Override
    public boolean interacting() {
        return controls.interacting();
    }

    @Override
    public void clearPreview() {
        controls.clearPreview();
    }

    public void show(Photo target, long token) {
        stop();
        generation = token;
        ready = false;
        controls.reset();
        controls.title(withoutExtension(target.fileName()));
        surface.error(null);
        // Videos take a while to open; show the window with the black surface instead of waiting.
        host.ready();
        Photo requested = target;
        loader.execute(() -> {
            Mpv created = null;
            double length = 0;
            String failure = null;
            try {
                if (!MpvNative.isAvailable()) {
                    throw new IllegalStateException("libmpv is not available");
                }
                created = Mpv.openRender(playerOptions());
                created.set("sub-visibility", "no");
                created.load(requested.path());
                long saved = host.listener().playbackPosition(requested.id());
                length = parseSeconds(created.property("duration"));
                if (saved > 0 && length > 0) {
                    double resume = Math.min(saved / 1000.0, Math.max(0, length - 0.5));
                    if (resume > 0) {
                        created.command("seek", Double.toString(resume), "absolute+exact");
                        awaitSeek(created);
                    }
                }
            } catch (Throwable e) {
                if (created != null) {
                    created.close();
                }
                created = null;
                failure = e.getMessage() == null ? "動画を再生できません" : e.getMessage();
            }
            Mpv result = created;
            double duration = length;
            String message = failure;
            SwingUtilities.invokeLater(() -> {
                if (token != generation || closed) {
                    if (result != null) {
                        result.close();
                    }
                    return;
                }
                if (result == null) {
                    surface.error(message);
                    controls.reset();
                    host.ready();
                    return;
                }
                player = result;
                try {
                    surface.play(result, () -> {
                        if (token == generation && !closed) {
                            prefetchAll(requested.path(), duration, token);
                        }
                    });
                    result.set("pause", "no");
                } catch (RuntimeException e) {
                    stop();
                    surface.error(e.getMessage() == null ? "動画を再生できません" : e.getMessage());
                    host.ready();
                    return;
                }
                playingPhotoId = requested.id();
                ready = true;
                controls.title(withoutExtension(requested.fileName()));
                controls.volume(parseInt(result.property("volume"), 100));
                controls.muted("yes".equals(result.property("mute")));
                controls.subtitleVisible(false);
                controls.speed(parseSeconds(result.property("speed")));
                controls.loop("inf".equals(result.property("loop-file")));
                chapters = result.chapters();
                controls.chapters(chapters, duration);
                progress.start();
                updateProgress();
                host.showOverlay();
                host.ready();
            });
        });
    }

    @Override
    public void stop() {
        generation++;
        if (previewTask != null) {
            previewTask.cancel(true);
            previewTask = null;
        }
        previewCache.clear();
        progress.stop();
        ready = false;
        jumpSeconds = 0;
        lastJumpNanos = 0;
        surface.stop();
        Mpv old = player;
        player = null;
        if (old != null) {
            double position = parseSeconds(old.property("time-pos"));
            double length = parseSeconds(old.property("duration"));
            // A video watched to the end starts from the beginning the next time.
            boolean finished = "yes".equals(old.property("eof-reached")) || (length > 0 && position >= length - 0.5);
            long millis = finished ? 0 : Math.round(position * 1000);
            long id = playingPhotoId;
            playingPhotoId = -1;
            old.close();
            if (id >= 0) {
                saves.execute(() -> host.listener().onPlaybackPosition(id, millis));
            }
        }
        controls.reset();
    }

    @Override
    public void close() {
        closed = true;
        stop();
        // Graceful shutdown lets the last position write finish before the viewer goes away.
        saves.shutdown();
        prefetcher.shutdown();
        loader.shutdownNow();
        surface.close();
    }

    @Override
    public void togglePlayback() {
        Mpv current = player;
        if (current == null) {
            return;
        }
        try {
            boolean paused = "yes".equals(current.property("pause"));
            if (paused && "yes".equals(current.property("eof-reached"))) {
                current.command("seek", "0", "absolute+exact");
            }
            current.set("pause", paused ? "no" : "yes");
            controls.progress(parseSeconds(current.property("time-pos")),
                    parseSeconds(current.property("duration")), !paused);
            host.toast(paused ? "再生" : "一時停止");
        } catch (RuntimeException e) {
            host.toast("再生できません");
        }
    }

    @Override
    public void seekToPercent(int percent) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        double duration = parseSeconds(current.property("duration"));
        if (duration <= 0) {
            return;
        }
        current.command("seek", Double.toString(duration * percent / 100), "absolute+exact");
        host.toast(percent + "%");
    }

    @Override
    public void jump(double seconds) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        double duration = parseSeconds(current.property("duration"));
        double position = parseSeconds(current.property("time-pos"));
        if (duration <= 0) {
            return;
        }
        double target = Math.max(0, Math.min(duration - 0.05, position + seconds));
        current.command("seek", Double.toString(target), "absolute+exact");
        long now = System.nanoTime();
        jumpSeconds = jumpTotal(seconds, jumpSeconds, now, lastJumpNanos);
        lastJumpNanos = now;
        host.toast(jumpMessage(jumpSeconds));
    }

    /**
     * Continues the running total when another jump follows in the same direction soon enough;
     * otherwise the new jump starts a fresh chain.
     */
    static double jumpTotal(double seconds, double previous, long now, long previousNanos) {
        boolean continuous = previous != 0 && previousNanos > 0 && now - previousNanos <= JUMP_CHAIN_NANOS
                && Math.signum(previous) == Math.signum(seconds);
        return continuous ? previous + seconds : seconds;
    }

    /** Formats an accumulated jump, e.g. {@code 20秒戻る} or {@code 30秒進む}. */
    static String jumpMessage(double total) {
        int amount = (int) Math.round(Math.abs(total));
        return amount + (total < 0 ? "秒戻る" : "秒進む");
    }

    /** Moves to the previous or next chapter, showing its title when mpv reports one. */
    @Override
    public void jumpChapter(int delta) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        if (chapters.isEmpty()) {
            host.toast("チャプターがありません");
            return;
        }
        double position = parseSeconds(current.property("time-pos"));
        int index = -1;
        for (int i = 0; i < chapters.size(); i++) {
            if (chapters.get(i).time() <= position + 0.2) {
                index = i;
            }
        }
        int target = Math.max(0, Math.min(chapters.size() - 1, index + delta));
        current.chapter(target);
        Mpv.Chapter chapter = chapters.get(target);
        host.toast(chapter.title().isEmpty() ? "チャプター " + (target + 1) : chapter.title());
    }

    @Override
    public void changeVolume(int delta) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        int level = (int) Math.max(0, Math.min(100, Math.rint(controls.volume()) + delta));
        controls.volume(level);
        current.set("volume", Double.toString(level));
        host.toast("音量 " + level + "%");
    }

    @Override
    public void toggleMute() {
        Mpv current = player;
        if (current == null) {
            return;
        }
        boolean muted = "yes".equals(current.property("mute"));
        current.set("mute", muted ? "no" : "yes");
        controls.muted(!muted);
        host.toast(muted ? "ミュート解除" : "ミュート");
    }

    @Override
    public void toggleSubtitle() {
        Mpv current = player;
        if (current == null) {
            return;
        }
        boolean visible = !"no".equals(current.property("sub-visibility"));
        current.set("sub-visibility", visible ? "no" : "yes");
        controls.subtitleVisible(!visible);
        host.toast(visible ? "字幕 OFF" : "字幕 ON");
    }

    @Override
    public void changeSpeed(double delta) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        double speed = parseSeconds(current.property("speed"));
        if (speed <= 0) {
            speed = 1;
        }
        setSpeed(Math.max(0.25, Math.min(2.0, Math.rint((speed + delta) * 100) / 100)));
    }

    private void setSpeed(double value) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        current.set("speed", Double.toString(value));
        controls.speed(value);
        host.toast(speedLabel(value) + "x");
    }

    private void setLoop(boolean enabled) {
        Mpv current = player;
        if (current == null) {
            return;
        }
        try {
            current.set("loop-file", enabled ? "inf" : "no");
            controls.loop(enabled);
            host.toast(enabled ? "ループ再生 オン" : "ループ再生 オフ");
        } catch (RuntimeException e) {
            host.toast("ループ再生を切り替えられません");
        }
    }

    private void updateProgress() {
        Mpv current = player;
        if (current == null) {
            return;
        }
        try {
            double position = parseSeconds(current.property("time-pos"));
            double duration = parseSeconds(current.property("duration"));
            boolean paused = "yes".equals(current.property("pause"));
            controls.progress(position, duration, paused);
        } catch (RuntimeException ignored) {
            // A property can be briefly unavailable while a new file is being loaded.
        }
    }

    /** Offers the audio tracks of the loaded file, with the one in use marked. */
    private void showTrackMenu(MouseEvent event) {
        Mpv mpv = player;
        List<Mpv.Track> audio = mpv == null ? List.of()
                : mpv.tracks().stream().filter(track -> "audio".equals(track.type())).toList();
        JPopupMenu menu = ARXContextMenu.of(m -> {
            if (audio.isEmpty()) {
                m.menu("音声トラックがありません").disableWhen(true);
            } else {
                m.menu("音声").disableWhen(true);
                for (Mpv.Track track : audio) {
                    m.radio(audioLabel(track)).selected(track.selected()).action(() -> selectAudio(mpv, track.id()));
                }
            }
        });
        menu.show(event.getComponent(), event.getX(), event.getY());
    }

    private void selectAudio(Mpv mpv, int id) {
        // The file may have changed while the menu was open.
        if (mpv == null || mpv != player) {
            return;
        }
        mpv.select("aid", id);
    }

    /** Reads a track's tag or title as a label; a radio item shows which one is in use. */
    static String audioLabel(Mpv.Track track) {
        String tag = track.lang() == null ? "" : track.lang().toLowerCase(Locale.ROOT);
        String language = switch (tag) {
        case "jpn", "ja" -> "日本語";
        case "eng", "en" -> "英語";
        default -> tag.isEmpty() ? "音声 " + track.id() : tag.toUpperCase(Locale.ROOT);
        };
        String title = track.title() == null ? "" : track.title().trim();

        return title.isEmpty() ? language : language + " — " + title;
    }

    /**
     * <p>
     * The player starts without a user config, so nothing sets an audio language. Broadcast recordings
     * often carry the secondary (dubbed) track first, and mpv would pick it; asking for Japanese makes
     * the original soundtrack the default while leaving other files to mpv's usual fallback.
     * </p>
     */
    static Map<String, String> playerOptions() {
        return Map.of("config", "no", "pause", "yes", "osc", "no", "keep-open", "yes", "alang", "jpn,ja");
    }

    /**
     * Waits until a seek has really finished, so the first frame shown is the resume position.
     * mpv updates {@code time-pos} the moment the seek is issued while the picture still shows the
     * first frame.
     */
    private static void awaitSeek(Mpv mpv) {
        long deadline = System.nanoTime() + 2_000_000_000L;
        while (System.nanoTime() < deadline) {
            try {
                if (!"yes".equals(mpv.property("seeking"))) {
                    return;
                }
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** Waits for the keyframe seek to finish, so the cached frame belongs to this hover. */
    private static boolean awaitPreviewSeek(Mpv mpv) {
        long deadline = System.nanoTime() + 600_000_000L;
        while (System.nanoTime() < deadline) {
            try {
                if (!"yes".equals(mpv.property("seeking"))) {
                    Thread.sleep(10);
                    return true;
                }
                Thread.sleep(5);
            } catch (RuntimeException e) {
                return false;
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    /**
     * Serves a thumbnail from the generated set. Missing ones show a placeholder; no image is
     * captured on demand, so hovering cannot compete with the background generation.
     */
    private void requestPreview(long seconds) {
        if (seconds < 0) {
            return;
        }
        BufferedImage cached = previewCache.get(seconds);
        if (cached != null) {
            controls.previewImage(seconds, cached);
        } else {
            controls.previewPending(seconds, previewTask != null);
        }
    }

    /** Seeks and renders one bucket; returns null when the seek did not finish. */
    private static BufferedImage captureAt(Mpv player, long seconds) {
        // A keyframe seek is enough, but wait for it to finish so no stale frame is cached.
        player.command("seek", Double.toString(seconds), "absolute");
        if (!awaitPreviewSeek(player)) {
            return null;
        }
        // A distant keyframe would make two neighbouring buckets show the same still.
        if (Math.abs(parseSeconds(player.property("time-pos")) - seconds) > 5) {
            player.command("seek", Double.toString(seconds), "absolute+exact");
            if (!awaitPreviewSeek(player)) {
                return null;
            }
        }
        return capture(player);
    }

    static int previewInterval(double duration) {
        if (duration <= 30 * 60) {
            return 15;
        }
        return duration <= 60 * 60 ? 30 : 60;
    }

    /**
     * Generates all seek thumbnails once, in order, on a separate player. Seeking
     * forwards through the video is far cheaper than jumping to each hovered position on demand.
     */
    private void prefetchAll(Path source, double duration, long token) {
        int interval = previewInterval(duration);
        previewTask = prefetcher.submit(() -> {
            try (Mpv preview = Mpv.openRender(Map.of("audio", "no", "config", "no", "pause", "yes",
                    "osc", "no", "hr-seek", "no"))) {
                if (Thread.currentThread().isInterrupted()) {
                    return;
                }
                preview.load(source);
                for (long time = 0; time <= (long) duration && !Thread.currentThread().isInterrupted(); time += interval) {
                    BufferedImage image = captureAt(preview, time);
                    long bucket = time;
                    if (image != null) {
                        SwingUtilities.invokeLater(() -> {
                            if (token == generation && !closed) {
                                previewCache.put(bucket, image);
                                controls.previewImage(bucket, image);
                            }
                        });
                    }
                }
            } catch (RuntimeException ignored) {
                // Playback continues when a seek preview cannot be generated.
            } finally {
                SwingUtilities.invokeLater(() -> {
                    if (token == generation && !closed) {
                        previewTask = null;
                        controls.previewComplete();
                    }
                });
            }
        });
    }

    /** Renders one small frame straight into a Swing image, without a PNG round trip. */
    private static BufferedImage capture(Mpv player) {
        int width = 320;
        int height = 180;
        int stride = ((width * 4 + 63) / 64) * 64;
        try (Arena arena = Arena.ofConfined()) {
            MemorySegment buffer = arena.allocate((long) stride * height, 64);
            player.renderFrame(width, height, stride, buffer);
            BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            int[] pixels = ((DataBufferInt) image.getRaster().getDataBuffer()).getData();
            MemorySegment heap = MemorySegment.ofArray(pixels);
            long rowBytes = (long) width * 4;
            for (int y = 0; y < height; y++) {
                MemorySegment.copy(buffer, (long) y * stride, heap, y * rowBytes, rowBytes);
            }
            return image;
        }
    }

    private static double parseSeconds(String value) {
        try {
            return value == null ? 0 : Double.parseDouble(value.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static int parseInt(String value, int fallback) {
        try {
            return value == null ? fallback : Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String withoutExtension(String name) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private static String speedLabel(double value) {
        return value == Math.rint(value) ? String.format(Locale.ROOT, "%.1f", value)
                : String.format(Locale.ROOT, "%.2f", value);
    }

    /** Connects the transport strip to this viewer. */
    private final class Actions implements VideoControls.Actions {

        @Override
        public void togglePlayback() {
            VideoViewer.this.togglePlayback();
        }

        @Override
        public void moveSection(int delta) {
            host.move(delta);
        }

        @Override
        public void jump(double seconds) {
            VideoViewer.this.jump(seconds);
        }

        @Override
        public void jumpChapter(int delta) {
            VideoViewer.this.jumpChapter(delta);
        }

        @Override
        public void seekPreview(double fraction) {
            Mpv current = player;
            if (current == null) {
                return;
            }
            double duration = parseSeconds(current.property("duration"));
            double target = duration * fraction;
            long now = System.nanoTime();
            if (now - lastScrubNanos >= 60_000_000L) {
                lastScrubNanos = now;
                // Exact seeks keep the picture in step with the knob; throttled so they stay smooth.
                current.command("seek", Double.toString(target), "absolute+exact");
            }
        }

        @Override
        public void seekCommit(double fraction) {
            Mpv current = player;
            if (current == null) {
                return;
            }
            lastScrubNanos = 0;
            double duration = parseSeconds(current.property("duration"));
            current.command("seek", Double.toString(duration * fraction), "absolute+exact");
        }

        @Override
        public void seekPreviewImage(long seconds) {
            requestPreview(seconds);
        }

        @Override
        public void controlsHover(boolean hovering) {
            host.hoveringControls(hovering);
        }

        @Override
        public void volumeChanged(int level) {
            Mpv current = player;
            if (current != null) {
                current.set("volume", Double.toString(level));
            }
        }

        @Override
        public void toggleMute() {
            VideoViewer.this.toggleMute();
        }

        @Override
        public void toggleSubtitle() {
            VideoViewer.this.toggleSubtitle();
        }

        @Override
        public void switchDisplay() {
            host.switchDisplay();
        }

        @Override
        public void speedChanged(double value) {
            VideoViewer.this.setSpeed(value);
        }

        @Override
        public void loopChanged(boolean enabled) {
            VideoViewer.this.setLoop(enabled);
        }
    }
}
