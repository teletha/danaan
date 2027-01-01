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
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The messages of the open session. The server's message list is always the source of truth; live
 * event deltas are applied on top of it so the conversation updates while the agent is running and
 * is reconciled with a fresh list when the execution ends or the event stream reconnects.
 */
public final class ConversationModel {

    private final List<ChatMessage> messages = new ArrayList<>();

    private final Map<String, ChatMessage> byId = new LinkedHashMap<>();

    private int syntheticIds;

    /** The loaded messages, oldest first. */
    public List<ChatMessage> messages() {
        return Collections.unmodifiableList(messages);
    }

    public ChatMessage message(String id) {
        return id == null ? null : byId.get(id);
    }

    public boolean isEmpty() {
        return messages.isEmpty();
    }

    /** Replaces the conversation with a freshly loaded message page, keeping unconfirmed sends visible. */
    public void load(List<ChatMessage> loaded) {
        List<ChatMessage> pending = new ArrayList<>();
        Set<String> knownServerIds = new HashSet<>();
        for (ChatMessage message : messages) {
            if (message.pending) {
                pending.add(message);
            } else if (message.id != null) {
                knownServerIds.add(message.id);
            }
        }
        Map<String, Integer> newServerUsers = new HashMap<>();
        if (loaded != null) {
            for (ChatMessage message : loaded) {
                if ("user".equals(message.type) && message.id != null && !knownServerIds.contains(message.id)) {
                    newServerUsers.merge(userKey(message), 1, Integer::sum);
                }
            }
        }
        messages.clear();
        byId.clear();
        if (loaded != null) {
            for (ChatMessage message : loaded) {
                if (message.id != null && byId.containsKey(message.id)) {
                    continue;
                }
                if (message.id != null) {
                    byId.put(message.id, message);
                }
                messages.add(message);
            }
        }
        for (ChatMessage message : pending) {
            String key = userKey(message);
            int matches = newServerUsers.getOrDefault(key, 0);
            if (matches > 0) {
                newServerUsers.put(key, matches - 1);
                continue;
            }
            if (message.id != null) {
                byId.put(message.id, message);
            }
            messages.add(message);
        }
    }

    /** Shows a user message immediately while the prompt request is still being accepted. */
    public ChatMessage optimisticUser(String text, List<Attachment> attachments) {
        ChatMessage message = new ChatMessage("pending-" + (++syntheticIds), "user", System.currentTimeMillis());
        message.text = text == null ? "" : text;
        if (attachments != null) {
            for (Attachment attachment : attachments) {
                if (attachment != null && attachment.name() != null && !attachment.name().isBlank()) {
                    message.attachments.add(attachment.name());
                }
            }
        }
        message.pending = true;
        messages.add(message);
        byId.put(message.id, message);
        return message;
    }

    /** Removes an optimistic message when sending failed. */
    public void remove(ChatMessage message) {
        if (message == null) {
            return;
        }
        if (messages.remove(message) && message.id != null) {
            byId.remove(message.id, message);
        }
    }

    private static String userKey(ChatMessage message) {
        return (message.text == null ? "" : message.text) + "\u0000" + String.join("\u0000", message.attachments);
    }

    /** Prepends an older page of messages. Returns true when anything was added. */
    public boolean prepend(List<ChatMessage> older) {
        if (older == null || older.isEmpty()) {
            return false;
        }
        List<ChatMessage> fresh = new ArrayList<>();
        for (ChatMessage message : older) {
            if (message.id != null && byId.containsKey(message.id)) {
                continue;
            }
            if (message.id != null) {
                byId.put(message.id, message);
            }
            fresh.add(message);
        }
        if (fresh.isEmpty()) {
            return false;
        }
        messages.addAll(0, fresh);
        return true;
    }

    /** Marks every assistant message as no longer streaming. */
    public void markFinished() {
        for (ChatMessage message : messages) {
            message.streaming = false;
        }
    }

    public ChatMessage textStarted(String messageId) {
        ChatMessage message = assistant(messageId);
        message.blocks.add(new ChatMessage.TextBlock());
        return message;
    }

    public ChatMessage textDelta(String messageId, String delta) {
        ChatMessage message = assistant(messageId);
        if (delta == null || delta.isEmpty()) {
            return message;
        }
        ChatMessage.TextBlock block = trailingText(message);
        if (block == null) {
            block = new ChatMessage.TextBlock();
            message.blocks.add(block);
        }
        block.text += delta;
        return message;
    }

    public ChatMessage textEnded(String messageId, String text) {
        ChatMessage message = assistant(messageId);
        if (text != null) {
            ChatMessage.TextBlock block = lastText(message);
            if (block == null) {
                block = new ChatMessage.TextBlock();
                message.blocks.add(block);
            }
            block.text = text;
        }
        return message;
    }

    public ChatMessage reasoningStarted(String messageId) {
        ChatMessage message = assistant(messageId);
        message.blocks.add(new ChatMessage.ReasoningBlock());
        return message;
    }

    public ChatMessage reasoningDelta(String messageId, String delta) {
        ChatMessage message = assistant(messageId);
        if (delta == null || delta.isEmpty()) {
            return message;
        }
        ChatMessage.ReasoningBlock block = trailingReasoning(message);
        if (block == null) {
            block = new ChatMessage.ReasoningBlock();
            message.blocks.add(block);
        }
        block.text += delta;
        return message;
    }

    public ChatMessage reasoningEnded(String messageId, String text) {
        ChatMessage message = assistant(messageId);
        if (text != null) {
            ChatMessage.ReasoningBlock block = lastReasoning(message);
            if (block == null) {
                block = new ChatMessage.ReasoningBlock();
                message.blocks.add(block);
            }
            block.text = text;
        }
        return message;
    }

    public ChatMessage toolInputStarted(String messageId, String toolId, String name) {
        ChatMessage message = assistant(messageId);
        ChatMessage.ToolBlock tool = tool(message, toolId);
        if (name != null && !name.isBlank()) {
            tool.name = name;
        }
        tool.status = "streaming";
        return message;
    }

    public ChatMessage toolInputDelta(String messageId, String toolId, String delta) {
        ChatMessage message = assistant(messageId);
        if (delta == null || delta.isEmpty()) {
            return message;
        }
        tool(message, toolId).input += delta;
        return message;
    }

    public ChatMessage toolInputEnded(String messageId, String toolId, String text) {
        ChatMessage message = assistant(messageId);
        if (text != null) {
            tool(message, toolId).input = ChatMessage.prettyJson(text);
        }
        return message;
    }

    public ChatMessage toolCalled(String messageId, String toolId, Object input) {
        ChatMessage message = assistant(messageId);
        ChatMessage.ToolBlock tool = tool(message, toolId);
        tool.status = "running";
        if (input instanceof Map<?, ?> map && !map.isEmpty()) {
            tool.input = Json.pretty(input);
        } else if (input instanceof String string && !string.isBlank()) {
            tool.input = ChatMessage.prettyJson(string);
        }
        return message;
    }

    public ChatMessage toolSuccess(String messageId, String toolId, Object content) {
        ChatMessage message = assistant(messageId);
        ChatMessage.ToolBlock tool = tool(message, toolId);
        tool.status = "completed";
        tool.output = ChatMessage.contentText(content);
        tool.error = "";
        return message;
    }

    public ChatMessage toolFailed(String messageId, String toolId, String error, Object content) {
        ChatMessage message = assistant(messageId);
        ChatMessage.ToolBlock tool = tool(message, toolId);
        tool.status = "error";
        tool.error = error == null ? "" : error;
        String output = ChatMessage.contentText(content);
        if (!output.isEmpty()) {
            tool.output = output;
        }
        return message;
    }

    private ChatMessage assistant(String messageId) {
        ChatMessage message = messageId == null ? null : byId.get(messageId);
        if (message == null) {
            String id = messageId != null ? messageId : "stream-" + (++syntheticIds);
            message = new ChatMessage(id, "assistant", System.currentTimeMillis());
            byId.put(id, message);
            messages.add(message);
        }
        message.streaming = true;
        return message;
    }

    private static ChatMessage.TextBlock trailingText(ChatMessage message) {
        int last = message.blocks.size() - 1;
        return last >= 0 && message.blocks.get(last) instanceof ChatMessage.TextBlock block ? block : null;
    }

    private static ChatMessage.TextBlock lastText(ChatMessage message) {
        for (int i = message.blocks.size() - 1; i >= 0; i--) {
            if (message.blocks.get(i) instanceof ChatMessage.TextBlock block) {
                return block;
            }
        }
        return null;
    }

    private static ChatMessage.ReasoningBlock trailingReasoning(ChatMessage message) {
        int last = message.blocks.size() - 1;
        return last >= 0 && message.blocks.get(last) instanceof ChatMessage.ReasoningBlock block ? block : null;
    }

    private static ChatMessage.ReasoningBlock lastReasoning(ChatMessage message) {
        for (int i = message.blocks.size() - 1; i >= 0; i--) {
            if (message.blocks.get(i) instanceof ChatMessage.ReasoningBlock block) {
                return block;
            }
        }
        return null;
    }

    private static ChatMessage.ToolBlock tool(ChatMessage message, String toolId) {
        String id = toolId == null ? "" : toolId;
        for (int i = message.blocks.size() - 1; i >= 0; i--) {
            if (message.blocks.get(i) instanceof ChatMessage.ToolBlock tool && id.equals(tool.id)) {
                return tool;
            }
        }
        ChatMessage.ToolBlock tool = new ChatMessage.ToolBlock(id);
        message.blocks.add(tool);
        return tool;
    }
}
