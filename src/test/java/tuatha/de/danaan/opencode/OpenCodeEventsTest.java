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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

class OpenCodeEventsTest {

    @Test
    void receivesHeartbeatAndDeltaEvents() throws Exception {
        CountDownLatch received = new CountDownLatch(2);
        List<OpenCodeEvent> events = new CopyOnWriteArrayList<>();
        List<OpenCodeEvents.Status> statuses = new CopyOnWriteArrayList<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/event", exchange -> {
            exchange.getResponseHeaders().add("Content-Type", "text/event-stream");
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write((": heartbeat\n\ndata: {\"type\":\"server.connected\",\"data\":{}}\n\n"
                        + "data: {\"type\":\"session.text.delta\",\"data\":{\"sessionID\":\"s\",\"assistantMessageID\":\"a\",\"ordinal\":0,\"delta\":\"hi\"}}\n\n")
                                .getBytes(StandardCharsets.UTF_8));
                out.flush();
                Thread.sleep(800);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        });
        server.start();
        OpenCodeEvents eventsClient = new OpenCodeEvents(new OpenCodeService.Service(
                "http://127.0.0.1:" + server.getAddress().getPort(), "secret"));
        try {
            eventsClient.start(new OpenCodeEvents.Listener() {
                @Override
                public void onEvent(OpenCodeEvent event) {
                    events.add(event);
                    received.countDown();
                }

                @Override
                public void onStatus(OpenCodeEvents.Status status) {
                    statuses.add(status);
                }
            });
            assertTrue(received.await(5, TimeUnit.SECONDS), "events were not received");
            assertEquals("server.connected", events.get(0).type());
            assertEquals("session.text.delta", events.get(1).type());
            assertEquals("hi", events.get(1).delta());
            assertTrue(statuses.contains(OpenCodeEvents.Status.CONNECTED));
        } finally {
            eventsClient.stop();
            server.stop(0);
        }
    }
}
