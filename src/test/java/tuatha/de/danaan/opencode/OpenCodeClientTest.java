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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Base64;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

class OpenCodeClientTest {

    private record Recorded(String method, String path, String query, String authorization, String body) {
    }

    private record Response(int status, String body) {
    }

    private HttpServer server;

    private OpenCodeClient client;

    private final List<Recorded> requests = new CopyOnWriteArrayList<>();

    private final Map<String, Deque<Response>> responses = new ConcurrentHashMap<>();

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            requests.add(new Recorded(method, path, exchange.getRequestURI().getRawQuery(),
                    exchange.getRequestHeaders().getFirst("Authorization"), body));
            Deque<Response> queue = responses.get(method + " " + path);
            Response response = queue == null ? null : queue.pollFirst();
            if (response == null) {
                response = new Response(404, "{\"error\":{\"message\":\"not found\"}}");
            }
            byte[] bytes = response.body().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(response.status(), bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
        client = new OpenCodeClient(new OpenCodeService.Service(
                "http://127.0.0.1:" + server.getAddress().getPort() + "/", "secret"));
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private void respond(String method, String path, int status, String body) {
        responses.computeIfAbsent(method + " " + path, key -> new ArrayDeque<>()).add(new Response(status, body));
    }

    private static String decode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    private static String expectedAuth() {
        return "Basic " + Base64.getEncoder().encodeToString("opencode:secret".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void listsSessionsWithLocationAndSearch() throws Exception {
        respond("GET", "/api/session", 200, """
                {"data":[
                  {"id":"ses_1","title":"Fix bug","location":{"directory":"D:\\\\work"},"agent":"build",
                   "model":{"id":"m","providerID":"p","variant":"xhigh"},"time":{"created":10,"updated":20}},
                  {"id":"child","parentID":"ses_1","title":"subagent","time":{"created":30,"updated":31}}
                ]}""");
        Path directory = Path.of("D:/work");
        List<SessionInfo> sessions = client.sessions(directory, "fix bug");

        assertEquals(1, sessions.size());
        SessionInfo session = sessions.get(0);
        assertEquals("ses_1", session.id());
        assertEquals("Fix bug", session.title());
        assertEquals("build", session.agent());
        assertEquals("p", session.model().providerID());
        assertEquals("xhigh", session.model().normalizedVariant());
        assertEquals(20, session.updated());

        Recorded request = requests.get(0);
        assertEquals("GET", request.method());
        assertEquals(expectedAuth(), request.authorization());
        String query = decode(request.query());
        assertTrue(query.contains("directory=" + directory.toAbsolutePath().normalize()), query);
        assertTrue(query.contains("search=fix bug"), query);
        assertTrue(query.contains("parentID=null"), query);
        assertTrue(query.contains("order=desc"), query);
        assertTrue(query.contains("archived=false"), query);
    }

    @Test
    void readsActiveSessions() throws Exception {
        respond("GET", "/api/session/active", 200, "{\"data\":{\"ses_1\":{\"type\":\"running\"},\"ses_2\":{\"type\":\"running\"}}}");
        assertEquals(List.of("ses_1", "ses_2"), List.copyOf(client.activeSessions()));
    }

    @Test
    void pagesMessagesChronologicallyAndFollowsCursor() throws Exception {
        respond("GET", "/api/session/ses_1/message", 200, """
                {"data":[
                  {"id":"m3","type":"user","time":{"created":3},"text":"newest"},
                  {"id":"m2","type":"assistant","time":{"created":2},"content":[]}
                ],"cursor":{"previous":"prev","next":"older-cursor"}}""");
        respond("GET", "/api/session/ses_1/message", 200, """
                {"data":[{"id":"m1","type":"user","time":{"created":1},"text":"oldest"}],
                 "cursor":{"previous":null,"next":null}}""");

        SessionPage page = client.messages("ses_1", null);
        assertEquals(List.of("m2", "m3"), page.messages().stream().map(m -> m.id).toList());
        assertEquals("older-cursor", page.olderCursor());
        assertTrue(decode(requests.get(0).query()).contains("order=desc"));
        assertTrue(decode(requests.get(0).query()).contains("limit=50"));

        SessionPage older = client.messages("ses_1", "older-cursor");
        assertEquals(List.of("m1"), older.messages().stream().map(m -> m.id).toList());
        assertEquals(null, older.olderCursor());
        assertTrue(decode(requests.get(1).query()).contains("cursor=older-cursor"));
        assertFalse(requests.get(1).query().contains("order="));
    }

    @Test
    void createsSessionWithLocationAgentAndModel() throws Exception {
        respond("POST", "/api/session", 200, "{\"data\":{\"id\":\"ses_new\",\"title\":\"\",\"time\":{\"created\":1}}}");
        SessionInfo created = client.createSession(Path.of("D:/work"), "plan", new ModelRef("m", "p", "high"));
        assertEquals("ses_new", created.id());

        Map<String, Object> body = Json.map(Json.parse(requests.get(0).body()));
        assertEquals(Path.of("D:/work").toAbsolutePath().normalize().toString(),
                Json.string(Json.map(body.get("location")), "directory"));
        assertEquals("plan", body.get("agent"));
        Map<String, Object> model = Json.map(body.get("model"));
        assertEquals("m", model.get("id"));
        assertEquals("p", model.get("providerID"));
        assertEquals("high", model.get("variant"));
    }

    @Test
    void sendsPromptWithAttachmentsAndInterrupts() throws Exception {
        respond("POST", "/api/session/ses_1/prompt", 200, "{\"data\":{}}");
        client.prompt("ses_1", "look", List.of(new Attachment("a.png", "file:///a.png")));
        Map<String, Object> body = Json.map(Json.parse(requests.get(0).body()));
        assertEquals("look", body.get("text"));
        List<Object> files = Json.list(body.get("files"));
        assertEquals(1, files.size());
        assertEquals("file:///a.png", Json.string(files.get(0), "uri"));
        assertEquals("a.png", Json.string(files.get(0), "name"));

        respond("POST", "/api/session/ses_1/interrupt", 200, "{}");
        client.interrupt("ses_1");
        assertEquals("POST", requests.get(1).method());
        assertTrue(requests.get(1).body().isEmpty());
    }

    @Test
    void repliesToPermissionsAndSwitchesSelectors() throws Exception {
        respond("POST", "/api/session/ses_1/permission/req_1/reply", 200, "{}");
        client.replyPermission("ses_1", "req_1", "always");
        assertEquals("always", Json.map(Json.parse(requests.get(0).body())).get("decision"));

        respond("POST", "/api/session/ses_1/agent", 200, "{}");
        client.selectAgent("ses_1", "plan");
        assertEquals("plan", Json.map(Json.parse(requests.get(1).body())).get("agent"));

        respond("POST", "/api/session/ses_1/model", 200, "{}");
        client.selectModel("ses_1", new ModelRef("m", "p", "low"));
        Map<String, Object> model = Json.map(Json.map(Json.parse(requests.get(2).body())).get("model"));
        assertEquals("m", model.get("id"));
        assertEquals("p", model.get("providerID"));
        assertEquals("low", model.get("variant"));

        respond("GET", "/api/session/ses_1/permission", 200,
                "{\"data\":[{\"id\":\"req_1\",\"sessionID\":\"ses_1\",\"action\":\"shell\",\"resources\":[\"rm -rf\"],\"message\":\"ok?\"}]}");
        List<PermissionRequest> pending = client.permissions("ses_1");
        assertEquals(1, pending.size());
        assertEquals("shell", pending.get(0).action());
        assertEquals(List.of("rm -rf"), pending.get(0).resources());
    }

    @Test
    void readsAgentsAndModelsForLocation() throws Exception {
        Path directory = Path.of("D:/work");
        respond("GET", "/api/agent", 200, """
                {"data":[
                  {"id":"build","name":"Build","mode":"primary","hidden":false,"description":"d"},
                  {"id":"compaction","name":"Compaction","mode":"primary","hidden":true}
                ]}""");
        respond("GET", "/api/model", 200, """
                {"data":[{"id":"m1","modelID":"m1","providerID":"p","name":"Model One","variants":["low","high"]},
                         {"id":"m2","providerID":"q","name":"Model Two","variants":[{"id":"max"}]}]}""");

        List<AgentInfo> agents = client.agents(directory);
        assertEquals(2, agents.size());
        assertTrue(agents.get(0).selectable());
        assertFalse(agents.get(1).selectable());

        List<ModelOption> models = client.models(directory);
        assertEquals(2, models.size());
        assertEquals("m1", models.get(0).modelID());
        assertEquals(List.of("low", "high"), models.get(0).variants());
        assertEquals("m2", models.get(1).modelID());
        assertEquals(List.of("max"), models.get(1).variants());

        assertTrue(decode(requests.get(0).query()).contains("location[directory]=" + directory.toAbsolutePath().normalize()));
        assertTrue(decode(requests.get(1).query()).contains("location[directory]=" + directory.toAbsolutePath().normalize()));
    }

    @Test
    void deletesAndRenames() throws Exception {
        respond("PATCH", "/api/session/ses_1", 200, "{\"data\":{\"id\":\"ses_1\"}}");
        client.renameSession("ses_1", "New title");
        assertEquals("New title", Json.map(Json.parse(requests.get(0).body())).get("title"));

        respond("DELETE", "/api/session/ses_1", 200, "{}");
        client.deleteSession("ses_1");
        assertEquals("DELETE", requests.get(1).method());
    }

    @Test
    void exposesServerErrorStatusAndMessage() {
        respond("POST", "/api/session/ses_1/prompt", 409, "{\"error\":{\"type\":\"conflict\",\"message\":\"session is busy\"}}");
        OpenCodeException error = assertThrows(OpenCodeException.class, () -> client.prompt("ses_1", "hi", List.of()));
        assertEquals(409, error.status());
        assertEquals("session is busy", error.getMessage());
        assertFalse(error.isConnectionFailure());
    }

    @Test
    void missingServiceIsAConnectionFailure() throws Exception {
        server.stop(0);
        OpenCodeException error = assertThrows(OpenCodeException.class, () -> client.sessions(null, null));
        assertNotNull(error.getMessage());
        assertTrue(error.isConnectionFailure());
    }
}
