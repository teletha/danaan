/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.media.ui;

import java.awt.image.BufferedImage;
import java.io.IOError;
import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntPredicate;

import javax.swing.SwingUtilities;

import tuatha.de.danaan.media.Photo;
import tuatha.de.danaan.media.store.Archives;
import tuatha.de.danaan.media.ui.ImageViewer.Frame;
import tuatha.de.danaan.media.ui.ImageViewer.Viewport;

/**
 * Prepares stills around the requested index. The EDT owns the window, cache and job admission;
 * workers only resolve sources and prepare pixels. No work is submitted beyond the worker count.
 */
final class ViewerFrames implements AutoCloseable {

    private static final int AHEAD = 4;

    private static final long MAX_BYTES = 192L * 1024 * 1024;

    private static final int WORKERS = 2;

    record Loaded(Photo photo, Frame frame, String error) {
        long bytes() {
            return frame == null ? 0 : (long) frame.image().getWidth() * frame.image().getHeight() * Integer.BYTES;
        }
    }

    private static final class Job {
        final int index;
        final Viewport viewport;
        volatile boolean obsolete;

        Job(int index, Viewport viewport) {
            this.index = index;
            this.viewport = viewport;
        }
    }

    private final int count;

    private final ViewerWindow.PhotoLoader source;

    private final Object sourceLock = new Object();

    private final IntPredicate canPrefetch;

    private final Function<Photo, BufferedImage> placeholder;

    private final BiConsumer<Integer, Loaded> display;

    private final ExecutorService workers = Executors.newFixedThreadPool(WORKERS, runnable -> {
        Thread thread = new Thread(runnable, "danaan-viewer-frame");
        thread.setDaemon(true);
        return thread;
    });

    private final Set<Job> running = new HashSet<>();

    private final Map<Integer, Loaded> cache = new HashMap<>();

    /** Avoids retrying speculative frames that could not fit in this window's byte budget. */
    private final Set<Integer> attempted = new HashSet<>();

    private List<Integer> window = List.of();

    private Viewport viewport;

    private int displayed = -1;

    private int requested = -1;

    private int direction;

    private long cachedBytes;

    private boolean stillDisplayed;

    private boolean closed;

    ViewerFrames(int count, ViewerWindow.PhotoLoader source, IntPredicate canPrefetch, Function<Photo, BufferedImage> placeholder,
            BiConsumer<Integer, Loaded> display) {
        this.count = count;
        this.source = source;
        this.canPrefetch = canPrefetch;
        this.placeholder = placeholder;
        this.display = display;
    }

    void viewport(Viewport value) {
        if (value.equals(viewport)) {
            return;
        }
        viewport = value;
        running.forEach(job -> job.obsolete = true);
        cache.clear();
        cachedBytes = 0;
        attempted.clear();
        schedule();
    }

    void request(int index, int direction) {
        requested = index;
        this.direction = direction;
        // Keep the backward neighbor of the visible frame until the next one actually arrives.
        List<Integer> next = window(displayed < 0 ? index : displayed);
        updateWindow(next.contains(index) ? next : window(index));
        Loaded ready = cache.get(index);
        if (ready != null) {
            deliver(ready);
        }
        schedule();
    }

    private void updateWindow(List<Integer> next) {
        if (!next.equals(window)) {
            window = next;
            attempted.clear();
            running.stream().filter(job -> !window.contains(job.index)).forEach(job -> job.obsolete = true);
            for (int cached : List.copyOf(cache.keySet())) {
                if (!window.contains(cached)) {
                    evict(cached);
                }
            }
        }
    }

    private List<Integer> window(int index) {
        // Cache priority: current, next, one step back, then the rest in travel order.
        Set<Integer> indices = new LinkedHashSet<>();
        indices.add(index);
        indices.add(Math.floorMod(index + direction, count));
        indices.add(Math.floorMod(index - direction, count));
        for (int offset = 2; offset <= AHEAD; offset++) {
            indices.add(Math.floorMod(index + direction * offset, count));
        }
        return List.copyOf(indices);
    }

    private void schedule() {
        if (closed || viewport == null || running.size() >= WORKERS) {
            return;
        }
        if (requested >= 0 && !running(requested)) {
            start(requested);
        }
        if (stillDisplayed) {
            for (int index : window.subList(1, window.size())) {
                if (running.size() >= WORKERS) {
                    break;
                }
                if (!cache.containsKey(index) && !running(index) && canPrefetch.test(index) && attempted.add(index)) {
                    start(index);
                }
            }
        }
    }

    private boolean running(int index) {
        return running.stream().anyMatch(job -> job.index == index && !job.obsolete);
    }

    private void start(int index) {
        Job job = new Job(index, viewport);
        running.add(job);
        workers.execute(() -> {
            Loaded loaded = load(job);
            SwingUtilities.invokeLater(() -> complete(job, loaded));
        });
    }

    private Loaded load(Job job) {
        Photo photo = null;
        try {
            // File-list sources may resolve through their own memoized metadata map.
            synchronized (sourceLock) {
                if (job.obsolete) {
                    return null;
                }
                photo = Objects.requireNonNull(source.load(job.index));
            }
            if (job.obsolete) {
                return null;
            }
            if (photo.isVideo()) {
                return new Loaded(photo, null, null);
            }
            byte[] bytes = Archives.read(photo);
            return job.obsolete ? null : new Loaded(photo, ImageViewer.prepare(photo, bytes, job.viewport), null);
        } catch (IOException | RuntimeException | IOError | LinkageError | OutOfMemoryError e) {
            if (job.obsolete) {
                return null;
            }
            if (photo != null && photo.catalogued() && placeholder != null) {
                try {
                    BufferedImage fallback = placeholder.apply(photo);
                    if (fallback != null) {
                        return new Loaded(photo, new Frame(fallback, fallback.getWidth(), fallback.getHeight()), null);
                    }
                } catch (RuntimeException | IOError | LinkageError ignored) {
                }
            }
            String detail = e.getMessage();
            return new Loaded(photo, null, detail == null ? "画像を読み込めません" : detail);
        }
    }

    private void complete(Job job, Loaded loaded) {
        running.remove(job);
        if (closed) {
            return;
        }
        if (!job.obsolete && loaded != null) {
            attempted.add(job.index);
            if (loaded.photo() == null || !loaded.photo().isVideo()) {
                remember(job.index, loaded);
            }
            if (job.index == requested) {
                deliver(loaded);
            }
        }
        schedule();
    }

    private void remember(int index, Loaded loaded) {
        if (loaded.bytes() > MAX_BYTES) {
            return;
        }
        evict(index);
        cache.put(index, loaded);
        cachedBytes += loaded.bytes();
        for (int i = window.size() - 1; cachedBytes > MAX_BYTES; i--) {
            evict(window.get(i));
        }
    }

    private void evict(int index) {
        Loaded removed = cache.remove(index);
        if (removed != null) {
            cachedBytes -= removed.bytes();
        }
    }

    private void deliver(Loaded loaded) {
        displayed = requested;
        requested = -1;
        stillDisplayed = loaded.photo() == null || !loaded.photo().isVideo();
        updateWindow(window(displayed));
        display.accept(displayed, loaded);
    }

    @Override
    public void close() {
        closed = true;
        running.forEach(job -> job.obsolete = true);
        workers.shutdownNow();
        cache.clear();
    }
}
