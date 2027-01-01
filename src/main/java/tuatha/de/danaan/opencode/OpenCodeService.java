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

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * Locates the shared OpenCode background service. OpenCode writes its URL and password to a
 * per-user service file; connecting to the same service shares sessions with the TUI and other
 * clients.
 */
public final class OpenCodeService {

    /** One discovered service endpoint and its password. */
    public record Service(String url, String password) {

        /** The base URL without a trailing slash. */
        public String base() {
            String value = url == null ? "" : url.trim();
            while (value.endsWith("/")) {
                value = value.substring(0, value.length() - 1);
            }
            return value;
        }

        /** The Basic authorization header value OpenCode expects. */
        public String authorization() {
            String token = Base64.getEncoder().encodeToString(("opencode:" + password).getBytes(StandardCharsets.UTF_8));
            return "Basic " + token;
        }
    }

    private OpenCodeService() {
    }

    /** The service file candidates in priority order. */
    static List<Path> candidates() {
        List<Path> candidates = new ArrayList<>();
        String xdg = System.getenv("XDG_STATE_HOME");
        if (xdg != null && !xdg.isBlank()) {
            candidates.add(Path.of(xdg).resolve("opencode").resolve("service.json"));
        }
        String home = System.getProperty("user.home");
        if (home != null && !home.isBlank()) {
            candidates.add(Path.of(home, ".local", "state", "opencode", "service.json"));
        }
        String local = System.getenv("LOCALAPPDATA");
        if (local != null && !local.isBlank()) {
            candidates.add(Path.of(local).resolve("opencode").resolve("service.json"));
        }
        return candidates;
    }

    /** Discovers the running service, or returns null when no usable service file exists. */
    public static Service discover() {
        for (Path candidate : candidates()) {
            if (!Files.isRegularFile(candidate)) {
                continue;
            }
            try {
                Map<String, Object> json = Json.map(Json.parse(Files.readString(candidate, StandardCharsets.UTF_8)));
                String url = Json.string(json, "url");
                String password = Json.string(json, "password");
                if (url != null && !url.isBlank() && password != null) {
                    return new Service(url, password);
                }
            } catch (Exception e) {
                // The service file can be caught mid-rewrite; the next attempt reads it again.
            }
        }
        return null;
    }
}
