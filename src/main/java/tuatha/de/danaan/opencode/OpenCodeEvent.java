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

/** A typed view over one event delivered by {@code GET /api/event}. */
public final class OpenCodeEvent {

    private final Map<String, Object> event;

    private final Map<String, Object> data;

    OpenCodeEvent(Map<String, Object> event) {
        this.event = event == null ? Map.of() : event;
        this.data = Json.map(this.event.get("data"));
    }

    /** The event type, e.g. {@code session.text.delta}. */
    public String type() {
        return Json.string(event, "type");
    }

    public String sessionId() {
        return Json.string(data, "sessionID");
    }

    public String assistantMessageId() {
        return Json.string(data, "assistantMessageID");
    }

    public String toolId() {
        return Json.string(data, "id");
    }

    public String toolName() {
        return Json.string(data, "name");
    }

    public String delta() {
        return Json.string(data, "delta");
    }

    public String text() {
        return Json.string(data, "text");
    }

    public Object input() {
        return data.get("input");
    }

    public Object content() {
        return data.get("content");
    }

    public String errorText() {
        Object error = data.get("error");
        return error == null ? Json.string(data, "error") : ChatMessage.errorText(error);
    }

    public String requestId() {
        String value = Json.string(data, "requestID");
        return value != null ? value : Json.string(data, "id");
    }

    public String title() {
        return Json.string(data, "title");
    }

    public String agent() {
        return Json.string(data, "agent");
    }

    public ModelRef model() {
        return ModelRef.parse(data.get("model"));
    }

    public String outcome() {
        return Json.string(data, "outcome");
    }

    public boolean executed() {
        return Json.bool(data, "executed");
    }

    public PermissionRequest permission() {
        return PermissionRequest.parse(data);
    }

    public FormRequest form() {
        Object nested = data.get("form");
        return FormRequest.parse(nested != null ? nested : data);
    }

    /** The settled form ID of @{code form.replied} or {@code form.cancelled}. */
    public String formId() {
        return Json.string(data, "id");
    }
}
