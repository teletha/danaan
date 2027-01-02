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
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Typed HTTP access to the shared OpenCode server. Every operation runs synchronously; callers
 * invoke it from a virtual thread and deliver the result to the event dispatch thread.
 */
public final class OpenCodeClient {

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    private static final int MESSAGE_PAGE_SIZE = 50;

    private static final int SESSION_PAGE_SIZE = 100;

    private volatile OpenCodeService.Service service;

    private final boolean fixedService;

    public OpenCodeClient() {
        this.fixedService = false;
    }

    /** Uses the given service instead of discovering one, primarily for tests. */
    public OpenCodeClient(OpenCodeService.Service service) {
        this.service = service;
        this.fixedService = true;
    }

    /** The current service, rediscovering the service file when it is not known yet. */
    public OpenCodeService.Service service() {
        OpenCodeService.Service current = service;
        if (current == null && !fixedService) {
            current = OpenCodeService.discover();
            if (current != null) {
                service = current;
            }
        }
        return current;
    }

    /** Forgets the current endpoint so the next request reads the service file again. */
    public void refreshService() {
        if (!fixedService) {
            service = OpenCodeService.discover();
        }
    }

    /** Sessions in the given folder (all folders when null), newest first. */
    public List<SessionInfo> sessions(Path directory, String search) throws OpenCodeException {
        return sessions(directory, search, Boolean.FALSE);
    }

    /** Every root session in every folder, including archived ones, across all pages. */
    public List<SessionInfo> allSessions() throws OpenCodeException {
        return sessions(null, null, null);
    }

    private List<SessionInfo> sessions(Path directory, String search, Boolean archived) throws OpenCodeException {
        List<SessionInfo> sessions = new ArrayList<>();
        String cursor = null;
        do {
            String query = cursor == null
                    ? query("limit", SESSION_PAGE_SIZE, "order", "desc", "parentID", "null",
                            "archived", archived == null ? null : String.valueOf(archived),
                            "directory", directory == null ? null : directory.toAbsolutePath().normalize().toString(),
                            "search", search == null || search.isBlank() ? null : search.strip())
                    : query("cursor", cursor);
            Object response = call("GET", "/api/session", query, null);
            for (Object item : Json.list(response, "data")) {
                SessionInfo info = SessionInfo.parse(item);
                if (!info.isChild()) {
                    sessions.add(info);
                }
            }
            cursor = Json.string(Json.map(Json.get(response, "cursor")), "next");
        } while (cursor != null && !cursor.isBlank());
        return sessions;
    }

    /** The IDs of sessions which are currently executing. */
    public Set<String> activeSessions() throws OpenCodeException {
        Object response = call("GET", "/api/session/active", "", null);
        return new LinkedHashSet<>(Json.map(Json.get(response, "data")).keySet());
    }

    /** One session by ID. */
    public SessionInfo session(String sessionId) throws OpenCodeException {
        Object response = call("GET", "/api/session/" + segment(sessionId), "", null);
        return SessionInfo.parse(Json.get(response, "data"));
    }

    /** Creates a session in the given folder. */
    public SessionInfo createSession(Path directory, String agent, ModelRef model) throws OpenCodeException {
        Map<String, Object> body = new LinkedHashMap<>();
        if (directory != null) {
            body.put("location", Json.object("directory", directory.toAbsolutePath().normalize().toString()));
        }
        if (agent != null && !agent.isBlank()) {
            body.put("agent", agent);
        }
        if (model != null) {
            body.put("model", modelJson(model));
        }
        Object response = call("POST", "/api/session", "", body);
        return SessionInfo.parse(Json.get(response, "data"));
    }

    public void renameSession(String sessionId, String title) throws OpenCodeException {
        call("PATCH", "/api/session/" + segment(sessionId), "", Json.object("title", title));
    }

    public void deleteSession(String sessionId) throws OpenCodeException {
        call("DELETE", "/api/session/" + segment(sessionId), "", null);
    }

    /** The newest page of messages (oldest first) and the cursor for the next older page. */
    public SessionPage messages(String sessionId, String cursor) throws OpenCodeException {
        String query = cursor == null || cursor.isBlank()
                ? query("limit", MESSAGE_PAGE_SIZE, "order", "desc")
                : query("limit", MESSAGE_PAGE_SIZE, "cursor", cursor);
        Object response = call("GET", "/api/session/" + segment(sessionId) + "/message", query, null);
        List<ChatMessage> messages = new ArrayList<>();
        for (Object item : Json.list(response, "data")) {
            messages.add(ChatMessage.parse(item));
        }
        Collections.reverse(messages);
        String older = Json.string(Json.map(Json.get(response, "cursor")), "next");
        return new SessionPage(messages, older == null || older.isBlank() ? null : older);
    }

    public void prompt(String sessionId, String text, List<Attachment> attachments) throws OpenCodeException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("text", text == null ? "" : text);
        if (attachments != null && !attachments.isEmpty()) {
            List<Map<String, Object>> files = new ArrayList<>();
            for (Attachment attachment : attachments) {
                files.add(Json.object("uri", attachment.uri(), "name", attachment.name()));
            }
            body.put("files", files);
        }
        call("POST", "/api/session/" + segment(sessionId) + "/prompt", "", body);
    }

    public void interrupt(String sessionId) throws OpenCodeException {
        call("POST", "/api/session/" + segment(sessionId) + "/interrupt", "", null);
    }

    public void replyPermission(String sessionId, String requestId, String decision) throws OpenCodeException {
        call("POST", "/api/session/" + segment(sessionId) + "/permission/" + segment(requestId) + "/reply", "",
                Json.object("decision", decision));
    }

    /** Pending permission requests of one session. */
    public List<PermissionRequest> permissions(String sessionId) throws OpenCodeException {
        Object response = call("GET", "/api/session/" + segment(sessionId) + "/permission", "", null);
        List<PermissionRequest> requests = new ArrayList<>();
        for (Object item : Json.list(response, "data")) {
            PermissionRequest request = PermissionRequest.parse(item);
            if (request != null) {
                requests.add(request);
            }
        }
        return requests;
    }

    /**
     * OpenCode Go allowances and Console workspace budgets for the location, or {@code null} when
     * the service is not signed in to a Console workspace.
     */
    public UsageLimits usageLimits(Path directory) throws OpenCodeException {
        Object response = call("GET", "/api/experimental/usage/limits", locationQuery(directory), null);
        return UsageLimits.parse(Json.get(response, "data"));
    }

    /** Pending forms or questions of one session. */
    public List<FormRequest> forms(String sessionId) throws OpenCodeException {
        Object response = call("GET", "/api/session/" + segment(sessionId) + "/form", "", null);
        List<FormRequest> forms = new ArrayList<>();
        for (Object item : Json.list(response, "data")) {
            FormRequest form = FormRequest.parse(item);
            if (form != null) {
                forms.add(form);
            }
        }
        return forms;
    }

    /** Submits the answers of one pending form. */
    public void replyForm(String sessionId, String formId, Map<String, Object> answer) throws OpenCodeException {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("answer", answer == null ? Map.of() : answer);
        call("POST", "/api/session/" + segment(sessionId) + "/form/" + segment(formId) + "/reply", "", body);
    }

    /** Cancels one pending form, passing the reason on to the asker. */
    public void cancelForm(String sessionId, String formId, String message) throws OpenCodeException {
        String query = message == null || message.isBlank() ? "" : query("message", message);
        call("POST", "/api/session/" + segment(sessionId) + "/form/" + segment(formId), query, null);
    }

    public void selectAgent(String sessionId, String agent) throws OpenCodeException {
        call("POST", "/api/session/" + segment(sessionId) + "/agent", "", Json.object("agent", agent));
    }

    public void selectModel(String sessionId, ModelRef model) throws OpenCodeException {
        call("POST", "/api/session/" + segment(sessionId) + "/model", "", Json.object("model", modelJson(model)));
    }

    /** The version reported by the running shared OpenCode service. */
    public String serverVersion() throws OpenCodeException {
        Object response = call("GET", "/api/info", "", null);
        String version = Json.string(response, "version");
        return version == null ? "" : version;
    }

    public List<AgentInfo> agents(Path directory) throws OpenCodeException {
        Object response = call("GET", "/api/agent", locationQuery(directory), null);
        List<AgentInfo> agents = new ArrayList<>();
        for (Object item : Json.list(response, "data")) {
            AgentInfo agent = AgentInfo.parse(item);
            if (agent.id() != null) {
                agents.add(agent);
            }
        }
        return agents;
    }

    public List<ModelOption> models(Path directory) throws OpenCodeException {
        Object response = call("GET", "/api/model", locationQuery(directory), null);
        List<ModelOption> models = new ArrayList<>();
        for (Object item : Json.list(response, "data")) {
            ModelOption model = ModelOption.parse(item);
            if (model != null) {
                models.add(model);
            }
        }
        return models;
    }

    /**
     * Integration IDs which currently have a configured connection. Returns an empty set when the
     * server exposes the endpoint but nothing is connected.
     */
    public Set<String> connectedProviders(Path directory) throws OpenCodeException {
        Object response = call("GET", "/api/integration", locationQuery(directory), null);
        Set<String> connected = new LinkedHashSet<>();
        for (Object item : Json.list(response, "data")) {
            Map<String, Object> integration = Json.map(item);
            String id = Json.string(integration, "id");
            if (id != null && !id.isBlank() && !Json.list(integration, "connections").isEmpty()) {
                connected.add(id);
            }
        }
        return connected;
    }

    /**
     * Provider IDs which are explicitly enabled for this location. Auto-discovered providers are
     * excluded so the model picker only offers providers the user actually configured.
     */
    public Set<String> enabledProviders(Path directory) throws OpenCodeException {
        Object response = call("GET", "/api/provider", locationQuery(directory), null);
        Set<String> enabled = new LinkedHashSet<>();
        for (Object item : Json.list(response, "data")) {
            Map<String, Object> provider = Json.map(item);
            String id = Json.string(provider, "id");
            if (id != null && !id.isBlank() && "enabled".equals(Json.string(provider, "activation"))) {
                enabled.add(id);
            }
        }
        return enabled;
    }

    private static String locationQuery(Path directory) {
        return directory == null ? ""
                : query("location[directory]", directory.toAbsolutePath().normalize().toString());
    }

    private static Map<String, Object> modelJson(ModelRef model) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", model.id());
        map.put("providerID", model.providerID());
        String variant = model.normalizedVariant();
        if (variant != null) {
            map.put("variant", variant);
        }
        return map;
    }

    private Object call(String method, String path, String query, Object body) throws OpenCodeException {
        boolean retried = false;
        while (true) {
            OpenCodeService.Service current = service();
            if (current == null) {
                throw new OpenCodeException(0, "OpenCode の共有サービスが見つかりません。opencode を起動してから再試行してください。");
            }
            try {
                String address = current.base() + path + (query == null || query.isEmpty() ? "" : "?" + query);
                HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(address))
                        .timeout(TIMEOUT)
                        .header("Authorization", current.authorization())
                        .header("Accept", "application/json");
                if (body != null) {
                    builder.header("Content-Type", "application/json")
                            .method(method, HttpRequest.BodyPublishers.ofString(Json.write(body), StandardCharsets.UTF_8));
                } else {
                    builder.method(method, HttpRequest.BodyPublishers.noBody());
                }
                HttpResponse<String> response = HTTP.send(builder.build(),
                        HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                int status = response.statusCode();
                if (status / 100 == 2) {
                    String text = response.body();
                    return text == null || text.isBlank() ? null : Json.parse(text);
                }
                if (!retried && (status == 401 || status == 403)) {
                    retried = true;
                    refreshService();
                    continue;
                }
                throw new OpenCodeException(status, errorMessage(response.body(), status));
            } catch (IOException e) {
                if (!retried) {
                    retried = true;
                    refreshService();
                    continue;
                }
                throw new OpenCodeException(0, "OpenCode サーバーに接続できません: " + message(e), e);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new OpenCodeException(0, "OpenCode サーバーへの接続が中断されました", e);
            } catch (RuntimeException e) {
                throw new OpenCodeException(0, "OpenCode サーバーの応答を解釈できません: " + message(e), e);
            }
        }
    }

    private static String message(Throwable error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }

    private static String errorMessage(String body, int status) {
        if (body != null && !body.isBlank()) {
            try {
                Object json = Json.parse(body);
                String message = Json.string(Json.map(Json.get(json, "error")), "message");
                if (message == null || message.isBlank()) {
                    message = Json.string(json, "message");
                }
                if (message != null && !message.isBlank()) {
                    return message;
                }
            } catch (RuntimeException e) {
                // Fall through to the raw body.
            }
            String text = body.strip();
            if (text.length() > 300) {
                text = text.substring(0, 300) + "…";
            }
            if (!text.isEmpty()) {
                return text;
            }
        }
        return "HTTP " + status;
    }

    private static String segment(String value) {
        return URLEncoder.encode(value == null ? "" : value, StandardCharsets.UTF_8).replace("+", "%20");
    }

    private static String query(Object... pairs) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; i + 1 < pairs.length; i += 2) {
            if (pairs[i + 1] == null) {
                continue;
            }
            if (out.length() > 0) {
                out.append('&');
            }
            out.append(URLEncoder.encode(String.valueOf(pairs[i]), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(String.valueOf(pairs[i + 1]), StandardCharsets.UTF_8));
        }
        return out.toString();
    }
}
