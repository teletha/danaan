/*
 * Copyright (C) 2026 The DANAAN Development Team
 *
 * Licensed under the MIT License (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *          https://opensource.org/licenses/MIT
 */
package tuatha.de.danaan.terminal.ui;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import kiss.I;
import kiss.JSON;

/**
 * Reads the local opencode server's active sessions so a console tab can show real work rather
 * than reacting to every terminal redraw.
 */
final class OpenCodeStatus {

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofMillis(700))
            .build();

    private static final Duration TIMEOUT = Duration.ofMillis(900);

    private OpenCodeStatus() {
    }

    /** Normalized directories which currently have at least one running session. */
    static Set<String> activeDirectories() {
        Service service = service();
        if (service == null) {
            return Set.of();
        }
        JSON active = get(service, "/api/session/active");
        if (active == null) {
            return Set.of();
        }
        Map<String, JSON> sessions;
        try {
            sessions = active.get("data").asMap(JSON.class);
        } catch (RuntimeException e) {
            return Set.of();
        }
        Set<String> directories = new HashSet<>();
        for (String id : sessions.keySet()) {
            JSON detail = get(service, "/api/session/" + URLEncoder.encode(id, StandardCharsets.UTF_8));
            if (detail == null) {
                continue;
            }
            try {
                String directory = detail.get("data").get("location").text("directory");
                if (directory != null && !directory.isBlank()) {
                    directories.add(directoryKey(Path.of(directory)));
                }
            } catch (RuntimeException e) {
                // A malformed session detail must not hide the others.
            }
        }
        return directories;
    }

    /** The key used to match a tab directory with the server's reported directory. */
    static String directoryKey(Path directory) {
        return directory.toAbsolutePath().normalize().toString().toLowerCase(Locale.ROOT);
    }

    private static Service service() {
        Path home = Path.of(System.getProperty("user.home"));
        String xdg = System.getenv("XDG_STATE_HOME");
        String local = System.getenv("LOCALAPPDATA");
        Path[] candidates = {
                xdg == null || xdg.isBlank() ? null : Path.of(xdg).resolve("opencode/service.json"),
                home.resolve(".local/state/opencode/service.json"),
                local == null || local.isBlank() ? null : Path.of(local).resolve("opencode/service.json")
        };
        for (Path candidate : candidates) {
            if (candidate == null || !Files.isRegularFile(candidate)) {
                continue;
            }
            try {
                JSON json = I.json(candidate);
                String url = json.text("url");
                String password = json.text("password");
                if (url != null && password != null) {
                    return new Service(url, password);
                }
            } catch (RuntimeException e) {
                // The service file can be caught mid-rewrite; the next poll tries again.
            }
        }
        return null;
    }

    private static JSON get(Service service, String path) {
        try {
            String base = service.url.endsWith("/")
                    ? service.url.substring(0, service.url.length() - 1)
                    : service.url;
            HttpRequest request = HttpRequest.newBuilder(URI.create(base + path))
                    .timeout(TIMEOUT)
                    .header("Authorization", "Basic " + Base64.getEncoder()
                            .encodeToString(("opencode:" + service.password).getBytes(StandardCharsets.UTF_8)))
                    .GET()
                    .build();
            HttpResponse<String> response = CLIENT.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                return null;
            }
            return I.json(response.body());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    private record Service(String url, String password) {
    }
}
