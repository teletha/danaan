/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.opencode;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/**
 * Subscribes to {@code GET /api/event} and reconnects when the stream drops. The event stream is
 * volatile by contract (slow consumers overflow and disconnects lose events), so callers treat the
 * {@link Status#CONNECTED} transition as a trigger to reload the authoritative state.
 */
public final class OpenCodeEvents {

    public enum Status {
        CONNECTING, CONNECTED, DISCONNECTED
    }

    public interface Listener {

        void onEvent(OpenCodeEvent event);

        default void onStatus(Status status) {
        }
    }

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private static final long RECONNECT_MIN = 500;

    private static final long RECONNECT_MAX = 5000;

    private final OpenCodeService.Service fixedService;

    private volatile boolean running;

    private volatile InputStream stream;

    private volatile Thread thread;

    public OpenCodeEvents() {
        this(null);
    }

    /** Connects to a fixed service instead of discovering the per-user service file. */
    public OpenCodeEvents(OpenCodeService.Service service) {
        this.fixedService = service;
    }

    /** Starts the subscription loop. Calling it while running has no effect. */
    public synchronized void start(Listener listener) {
        if (running) {
            return;
        }
        running = true;
        thread = Thread.ofVirtual().name("danaan-opencode-events").start(() -> loop(listener));
    }

    /** Stops the subscription and closes the open stream. */
    public void stop() {
        running = false;
        close(stream);
        Thread current = thread;
        if (current != null) {
            current.interrupt();
        }
    }

    private void loop(Listener listener) {
        long delay = RECONNECT_MIN;
        Status last = null;
        while (running) {
            OpenCodeService.Service service = fixedService != null ? fixedService : OpenCodeService.discover();
            if (service == null) {
                last = notifyStatus(listener, last, Status.DISCONNECTED);
                sleep(1500);
                continue;
            }
            last = notifyStatus(listener, last, Status.CONNECTING);
            InputStream body = null;
            boolean connected = false;
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(service.base() + "/api/event"))
                        .header("Authorization", service.authorization())
                        .header("Accept", "text/event-stream")
                        .GET()
                        .build();
                HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
                body = response.body();
                if (response.statusCode() != 200) {
                    throw new IOException("HTTP " + response.statusCode());
                }
                if (!running) {
                    break;
                }
                stream = body;
                connected = true;
                last = notifyStatus(listener, last, Status.CONNECTED);
                delay = RECONNECT_MIN;
                SseParser parser = new SseParser();
                try (BufferedReader reader = new BufferedReader(new InputStreamReader(body, StandardCharsets.UTF_8))) {
                    String line;
                    while (running && (line = reader.readLine()) != null) {
                        Map<String, Object> event = parser.accept(line);
                        if (event != null) {
                            try {
                                listener.onEvent(new OpenCodeEvent(event));
                            } catch (RuntimeException e) {
                                // A listener failure must not kill the stream.
                            }
                        }
                    }
                }
            } catch (IOException e) {
                // The stream closed or the server restarted; reconnect below.
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            } finally {
                stream = null;
                close(body);
            }
            if (!running) {
                break;
            }
            last = notifyStatus(listener, last, Status.DISCONNECTED);
            sleep(delay);
            delay = connected ? RECONNECT_MIN : Math.min(RECONNECT_MAX, delay * 2);
        }
        notifyStatus(listener, last, Status.DISCONNECTED);
    }

    private static Status notifyStatus(Listener listener, Status last, Status status) {
        if (status != last) {
            try {
                listener.onStatus(status);
            } catch (RuntimeException e) {
                // Status observers are UI code; their failures do not affect reconnection.
            }
        }
        return status;
    }

    private static void close(InputStream stream) {
        if (stream != null) {
            try {
                stream.close();
            } catch (IOException e) {
                // Already closed.
            }
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
