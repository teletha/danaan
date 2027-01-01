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

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

/** Compares the running OpenCode server version with the latest npm CLI release. */
public final class OpenCodeUpdates {

    /** The update check outcome shown in the OpenCode panel. */
    public record Result(String running, String latest, boolean available) {
    }

    private record Snapshot(long fetchedAt, String latest) {
    }

    private static final String REGISTRY_URL = "https://registry.npmjs.org/@opencode/cli/latest";

    private static final long CACHE_MILLIS = Duration.ofHours(12).toMillis();

    private static final long RETRY_MILLIS = Duration.ofMinutes(5).toMillis();

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

    private static volatile Snapshot snapshot;

    private OpenCodeUpdates() {
    }

    /**
     * Checks whether a newer {@code @opencode/cli} release exists for the running server version.
     * Network failures return an unavailability result instead of throwing.
     */
    public static Result check(String running) {
        String latest = latestVersion();
        String current = normalize(running);
        return new Result(current, latest, !current.isEmpty() && !latest.isEmpty() && compare(latest, current) > 0);
    }

    static String latestVersion() {
        long now = System.currentTimeMillis();
        Snapshot current = snapshot;
        if (current != null) {
            long age = now - current.fetchedAt();
            if (!current.latest().isEmpty() && age < CACHE_MILLIS
                    || current.latest().isEmpty() && age < RETRY_MILLIS) {
                return current.latest();
            }
        }
        synchronized (OpenCodeUpdates.class) {
            current = snapshot;
            now = System.currentTimeMillis();
            if (current != null) {
                long age = now - current.fetchedAt();
                if (!current.latest().isEmpty() && age < CACHE_MILLIS
                        || current.latest().isEmpty() && age < RETRY_MILLIS) {
                    return current.latest();
                }
            }
            try {
                HttpRequest request = HttpRequest.newBuilder(URI.create(REGISTRY_URL))
                        .timeout(Duration.ofSeconds(10))
                        .header("Accept", "application/json")
                        .header("User-Agent", "ToyBox")
                        .GET()
                        .build();
                HttpResponse<String> response = HTTP.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (response.statusCode() / 100 != 2) {
                    throw new IOException("npm registry HTTP " + response.statusCode());
                }
                String version = normalize(Json.string(Json.map(Json.parse(response.body())), "version"));
                snapshot = new Snapshot(now, version);
                return version;
            } catch (IOException | RuntimeException | InterruptedException e) {
                if (e instanceof InterruptedException) {
                    Thread.currentThread().interrupt();
                }
                String fallback = current == null ? "" : current.latest();
                snapshot = new Snapshot(now, fallback);
                return fallback;
            }
        }
    }

    static int compare(String left, String right) {
        String[] a = normalize(left).split("\\.");
        String[] b = normalize(right).split("\\.");
        int length = Math.max(a.length, b.length);
        for (int i = 0; i < length; i++) {
            int av = i < a.length ? number(a[i]) : 0;
            int bv = i < b.length ? number(b[i]) : 0;
            if (av != bv) {
                return Integer.compare(av, bv);
            }
        }
        return normalize(left).compareToIgnoreCase(normalize(right));
    }

    private static int number(String part) {
        int end = 0;
        while (end < part.length() && Character.isDigit(part.charAt(end))) {
            end++;
        }
        if (end == 0) {
            return 0;
        }
        try {
            return Integer.parseInt(part.substring(0, end));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static String normalize(String version) {
        if (version == null) {
            return "";
        }
        String value = version.strip();
        if (value.startsWith("v") || value.startsWith("V")) {
            value = value.substring(1);
        }
        return value;
    }
}
