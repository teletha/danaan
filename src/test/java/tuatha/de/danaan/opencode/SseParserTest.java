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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class SseParserTest {

    @Test
    void yieldsEventOnBlankLineAndIgnoresHeartbeat() {
        SseParser parser = new SseParser();
        assertNull(parser.accept(": heartbeat"));
        assertNull(parser.accept("data: {\"type\":\"session.text.delta\",\"data\":{\"delta\":\"a\"}}"));
        Map<String, Object> event = parser.accept("");
        assertNotNull(event);
        assertEquals("session.text.delta", Json.string(event, "type"));
        assertEquals("a", Json.string(Json.map(event.get("data")), "delta"));
        assertNull(parser.accept(""));
    }

    @Test
    void joinsMultilineData() {
        SseParser parser = new SseParser();
        List<Map<String, Object>> events = new ArrayList<>();
        for (String line : List.of("event: custom", "data: {\"a\":", "data: 1}", "")) {
            Map<String, Object> event = parser.accept(line);
            if (event != null) {
                events.add(event);
            }
        }
        assertEquals(1, events.size());
        assertEquals("custom", Json.string(events.get(0), "type"));
        assertEquals(1L, events.get(0).get("a"));
    }

    @Test
    void ignoresMalformedFrame() {
        SseParser parser = new SseParser();
        parser.accept("data: not json");
        assertNull(parser.accept(""));
    }
}
