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

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** One message of an OpenCode session, converted into blocks the GUI can draw. */
public final class ChatMessage {

    /** One piece of an assistant message. */
    public sealed interface Block permits TextBlock, ReasoningBlock, ToolBlock {
    }

    /** Markdown text produced by the assistant. */
    public static final class TextBlock implements Block {

        public String text = "";
    }

    /** The model's reasoning, shown in a collapsible block. */
    public static final class ReasoningBlock implements Block {

        public String text = "";
    }

    /** One tool call and its current state. */
    public static final class ToolBlock implements Block {

        public final String id;

        public String name = "";

        /** One of {@code streaming}, {@code running}, {@code completed} or {@code error}. */
        public String status = "streaming";

        public String input = "";

        public String output = "";

        public String error = "";

        public ToolBlock(String id) {
            this.id = id == null ? "" : id;
        }
    }

    public final String id;

    public final String type;

    public final long created;

    /** The text of user, system, shell and notice messages. */
    public String text = "";

    /** File names attached to a user message. */
    public final List<String> attachments = new ArrayList<>();

    public String agent;

    public ModelRef model;

    public String outcome;

    public String error;

    /** The background job kind when a synthetic message is a background result, otherwise null. */
    public String backgroundKind;

    /** The background job state when a synthetic message is a background result. */
    public String backgroundState;

    /** The command for a shell message or a background shell result, or null for other notices. */
    public String shellCommand;

    /** The final state for a shell message or a background shell result, or null when unknown. */
    public String shellState;

    /** The output body for a shell message or a background shell result. */
    public String shellOutput;

    /** Assistant generation timestamps in epoch milliseconds, zero when not reported. */
    public long firstToken;

    public long completed;

    /** Output tokens reported for a completed assistant message, zero when unknown. */
    public long outputTokens;

    public boolean streaming;

    /** True for a locally shown user message which has not yet appeared in the server page. */
    public boolean pending;

    public final List<Block> blocks = new ArrayList<>();

    ChatMessage(String id, String type, long created) {
        this.id = id;
        this.type = type == null ? "" : type;
        this.created = created;
    }

    /** Converts one message object from {@code GET /api/session/{id}/message}. */
    public static ChatMessage parse(Object json) {
        Map<String, Object> map = Json.map(json);
        String type = Json.string(map, "type");
        long created = Json.number(Json.map(map.get("time")), "created", 0);
        ChatMessage message = new ChatMessage(Json.string(map, "id"), type, created);
        switch (message.type) {
        case "user" -> {
            message.text = text(Json.string(map, "text"));
            for (Object item : Json.list(map.get("files"))) {
                Map<String, Object> file = Json.map(item);
                String name = Json.string(file, "name");
                if (name == null || name.isBlank()) {
                    name = Json.string(file, "description");
                }
                message.attachments.add(name == null || name.isBlank() ? "添付ファイル" : name);
            }
        }
        case "assistant" -> {
            message.agent = Json.string(map, "agent");
            message.model = ModelRef.parse(map.get("model"));
            message.error = errorText(map.get("error"));
            Map<String, Object> time = Json.map(map.get("time"));
            message.firstToken = Json.number(time, "firstToken", 0);
            message.completed = Json.number(time, "completed", 0);
            message.outputTokens = Json.number(Json.map(map.get("tokens")), "output", 0);
            for (Object item : Json.list(map.get("content"))) {
                parseBlock(message, item);
            }
        }
        case "system", "skill" -> message.text = text(Json.string(map, "text"));
        case "synthetic" -> {
            String value = text(Json.string(map, "text"));
            if (!parseBackgroundResult(message, value)) {
                message.text = value;
            }
        }
        case "shell" -> {
            String command = Json.string(map, "command");
            String status = Json.string(map, "status");
            String output = Json.string(map, "output");
            message.shellCommand = command == null ? "" : command;
            message.shellState = status;
            message.shellOutput = output == null ? "" : output;
            StringBuilder notice = new StringBuilder();
            if (command != null) {
                notice.append("$ ").append(command);
            }
            if (status != null) {
                notice.append(notice.length() == 0 ? "" : " ").append("[").append(status).append("]");
            }
            if (output != null && !output.isBlank()) {
                notice.append('\n').append(output);
            }
            message.text = notice.toString();
        }
        case "compaction" -> {
            String status = Json.string(map, "status");
            message.outcome = status;
            message.error = errorText(map.get("error"));
            String summary = Json.string(map, "summary");
            message.text = summary == null ? "" : summary;
        }
        case "idle" -> {
            message.outcome = Json.string(map, "outcome");
            message.error = errorText(map.get("error"));
        }
        case "agent-switched" -> message.text = Json.string(map, "agent");
        case "model-switched" -> {
            message.model = ModelRef.parse(map.get("model"));
            message.text = message.model == null ? null : message.model.label();
        }
        default -> {
            String value = Json.string(map, "text");
            if (value != null) {
                message.text = value;
            }
        }
        }
        return message;
    }

    private static void parseBlock(ChatMessage message, Object item) {
        Map<String, Object> part = Json.map(item);
        String kind = Json.string(part, "type");
        if (kind == null) {
            return;
        }
        switch (kind) {
        case "text" -> {
            TextBlock block = new TextBlock();
            block.text = text(Json.string(part, "text"));
            message.blocks.add(block);
        }
        case "reasoning" -> {
            ReasoningBlock block = new ReasoningBlock();
            block.text = text(Json.string(part, "text"));
            message.blocks.add(block);
        }
        case "tool" -> message.blocks.add(parseTool(part));
        default -> {
            // Unknown content kinds are ignored so a newer server cannot break the view.
        }
        }
    }

    private static ToolBlock parseTool(Map<String, Object> part) {
        ToolBlock tool = new ToolBlock(Json.string(part, "id"));
        tool.name = text(Json.string(part, "name"));
        Map<String, Object> state = Json.map(part.get("state"));
        String status = Json.string(state, "status");
        if (status != null) {
            tool.status = status;
        }
        Object input = state.get("input");
        if (input instanceof String string) {
            tool.input = prettyJson(string);
        } else if (input != null) {
            tool.input = Json.pretty(input);
        }
        tool.output = contentText(state.get("content"));
        tool.error = errorText(state.get("error"));
        return tool;
    }

    /** Joins the text parts of a tool result. */
    public static String contentText(Object content) {
        if (content == null) {
            return "";
        }
        if (!(content instanceof List<?>)) {
            return content instanceof String string ? string : Json.pretty(content);
        }
        StringBuilder out = new StringBuilder();
        for (Object item : Json.list(content)) {
            if (item == null) {
                continue;
            }
            String text;
            if (item instanceof Map<?, ?>) {
                String value = Json.string(item, "text");
                text = value != null ? value : Json.pretty(item);
            } else {
                text = String.valueOf(item);
            }
            if (out.length() > 0) {
                out.append('\n');
            }
            out.append(text);
        }
        return out.toString();
    }

    /** Extracts the readable message from a structured error. */
    static String errorText(Object error) {
        if (error == null) {
            return null;
        }
        if (error instanceof String string) {
            return string.isBlank() ? null : string;
        }
        Map<String, Object> map = Json.map(error);
        String message = Json.string(map, "message");
        return message == null || message.isBlank() ? Json.pretty(error) : message;
    }

    /** Formats a JSON string for a tool card, falling back to the raw text. */
    static String prettyJson(String value) {
        if (value == null) {
            return "";
        }
        try {
            return Json.pretty(Json.parse(value));
        } catch (RuntimeException e) {
            return value;
        }
    }

    /**
     * Converts the synthetic {@code <background-result>} wrapper into a notice like the regular
     * shell messages. The command attribute can contain quotes and newlines, so the opening tag is
     * located by its closing quote-delimiter and the command is read as the final attribute rather
     * than by XML parsing.
     */
    private static boolean parseBackgroundResult(ChatMessage message, String value) {
        if (value == null) {
            return false;
        }
        String trimmed = value.strip();
        String closing = "</background-result>";
        if (!trimmed.startsWith("<background-result") || !trimmed.endsWith(closing)) {
            return false;
        }
        int openEnd = openingTagEnd(trimmed);
        int close = trimmed.length() - closing.length();
        if (openEnd < 0 || openEnd >= close) {
            return false;
        }
        String head = trimmed.substring("<background-result".length(), openEnd);
        String body = trimmed.substring(openEnd + 1, close).strip();
        String kind = attribute(head, "kind");
        String state = attribute(head, "state");
        message.backgroundKind = kind;
        message.backgroundState = state;
        StringBuilder notice = new StringBuilder();
        if ("shell".equals(kind)) {
            String command = attribute(head, "command");
            message.shellCommand = command == null ? "" : command;
            message.shellState = state;
            message.shellOutput = body;
            notice.append("$ ").append(message.shellCommand);
            if (state != null) {
                notice.append(" [").append(state).append("]");
            }
        } else {
            notice.append("subagent".equals(kind) ? "バックグラウンドのサブエージェント" : "バックグラウンド処理");
            if (state != null) {
                notice.append(" [").append(state).append("]");
            }
        }
        if (!body.isBlank()) {
            notice.append('\n').append(body);
        }
        message.text = notice.toString();
        return true;
    }

    /** Finds the '>' ending the opening tag, allowing quoted attribute values to span lines. */
    private static int openingTagEnd(String text) {
        int from = "<background-result".length();
        for (int i = from; i + 1 < text.length(); i++) {
            if (text.charAt(i) == '"' && text.charAt(i + 1) == '>') {
                int next = i + 2;
                if (next >= text.length() || text.charAt(next) == '\n' || text.charAt(next) == '\r') {
                    return i + 1;
                }
            }
        }
        return text.indexOf('>', from);
    }

    private static String attribute(String head, String name) {
        String marker = name + "=\"";
        int start = head.indexOf(marker);
        if (start < 0) {
            return null;
        }
        start += marker.length();
        if ("command".equals(name)) {
            int end = head.length();
            if (end > start && head.charAt(end - 1) == '"') {
                end--;
            }
            return start <= end ? head.substring(start, end) : null;
        }
        int end = head.indexOf('"', start);
        return end < 0 ? null : head.substring(start, end);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    /** Whether the conversation view shows this message. */
    public boolean visible() {
        return switch (type) {
        case "user", "assistant", "system", "synthetic", "skill", "shell", "compaction" -> true;
        case "idle" -> error != null || (outcome != null && !"succeeded".equals(outcome));
        default -> false;
        };
    }

    /** The notice line for non-chat messages; empty when there is nothing to say. */
    public String noticeText() {
        return switch (type) {
        case "system", "synthetic" -> text;
        case "skill" -> text.isBlank() ? "スキルを有効にしました" : text;
        case "shell" -> text;
        case "compaction" -> {
            if ("failed".equals(outcome)) {
                yield "コンテキストの圧縮に失敗しました" + (error == null ? "" : ": " + error);
            }
            yield "コンテキストを圧縮しました";
        }
        case "idle" -> "実行に失敗しました" + (error == null ? "" : ": " + error);
        default -> text;
        };
    }
}
