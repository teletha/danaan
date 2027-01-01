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

import java.util.Map;

/** Accumulates Server-Sent Events lines and yields one JSON event per blank line. */
final class SseParser {

    private final StringBuilder data = new StringBuilder();

    private String event;

    /**
     * Feeds one line without its line terminator.
     *
     * @param line the raw line
     * @return the parsed event when this line completed one, or null
     */
    Map<String, Object> accept(String line) {
        if (line == null) {
            return null;
        }
        if (line.isEmpty()) {
            return dispatch();
        }
        if (line.startsWith(":")) {
            // Comment, including the server's heartbeat.
            return null;
        }
        int colon = line.indexOf(':');
        String field = colon < 0 ? line : line.substring(0, colon);
        String value = colon < 0 ? "" : line.substring(colon + 1);
        if (value.startsWith(" ")) {
            value = value.substring(1);
        }
        switch (field) {
        case "data" -> {
            if (data.length() > 0) {
                data.append('\n');
            }
            data.append(value);
        }
        case "event" -> event = value;
        default -> {
            // id, retry and unknown fields are not needed by this client.
        }
        }
        return null;
    }

    private Map<String, Object> dispatch() {
        String payload = data.toString();
        String name = event;
        data.setLength(0);
        event = null;
        if (payload.isBlank()) {
            return null;
        }
        try {
            Map<String, Object> json = Json.map(Json.parse(payload));
            if (json.isEmpty()) {
                return null;
            }
            if (name != null && !name.isBlank() && Json.string(json, "type") == null) {
                json.put("type", name);
            }
            return json;
        } catch (RuntimeException e) {
            // A malformed frame must not stop the stream.
            return null;
        }
    }
}
