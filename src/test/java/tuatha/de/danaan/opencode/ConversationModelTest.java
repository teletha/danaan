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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class ConversationModelTest {

    private static Map<String, Object> map(String json) {
        return Json.map(Json.parse(json));
    }

    @Test
    void parsesUserAndAssistantMessages() {
        ChatMessage user = ChatMessage.parse(map(
                "{\"id\":\"u1\",\"type\":\"user\",\"time\":{\"created\":10},\"text\":\"hello\",\"files\":[{\"name\":\"a.png\"}]}"));
        assertEquals("u1", user.id);
        assertEquals("hello", user.text);
        assertEquals(List.of("a.png"), user.attachments);
        assertTrue(user.visible());

        ChatMessage assistant = ChatMessage.parse(map("""
                {"id":"a1","type":"assistant","time":{"created":20},"agent":"build",
                 "model":{"id":"m","providerID":"p","variant":"default"},
                 "content":[{"type":"reasoning","text":"think"},
                            {"type":"text","text":"answer"},
                            {"type":"tool","id":"call_1","name":"shell",
                             "state":{"status":"completed","input":{"command":"dir"},
                                      "content":[{"type":"text","text":"out"}]}}]}
                """));
        assertEquals("a1", assistant.id);
        assertEquals("build", assistant.agent);
        assertEquals("p/m", assistant.model.display());
        assertNull(assistant.model.normalizedVariant());
        assertEquals(3, assistant.blocks.size());
        assertEquals("think", ((ChatMessage.ReasoningBlock) assistant.blocks.get(0)).text);
        assertEquals("answer", ((ChatMessage.TextBlock) assistant.blocks.get(1)).text);
        ChatMessage.ToolBlock tool = (ChatMessage.ToolBlock) assistant.blocks.get(2);
        assertEquals("call_1", tool.id);
        assertEquals("shell", tool.name);
        assertEquals("completed", tool.status);
        assertTrue(tool.input.contains("\"command\": \"dir\""));
        assertEquals("out", tool.output);
    }

    @Test
    void appliesStreamingTextAndReasoningDeltas() {
        ConversationModel model = new ConversationModel();
        model.load(List.of(ChatMessage.parse(map("{\"id\":\"u1\",\"type\":\"user\",\"time\":{\"created\":1},\"text\":\"hi\"}"))));

        model.reasoningStarted("a1");
        model.reasoningDelta("a1", "thin");
        model.reasoningDelta("a1", "k");
        model.reasoningEnded("a1", null);
        model.textStarted("a1");
        model.textDelta("a1", "hel");
        model.textDelta("a1", "lo");
        model.textEnded("a1", "hello");

        ChatMessage assistant = model.message("a1");
        assertNotNull(assistant);
        assertTrue(assistant.streaming);
        assertEquals(2, assistant.blocks.size());
        assertEquals("think", ((ChatMessage.ReasoningBlock) assistant.blocks.get(0)).text);
        assertEquals("hello", ((ChatMessage.TextBlock) assistant.blocks.get(1)).text);
        assertEquals(2, model.messages().size());
    }

    @Test
    void createsTextBlockWhenStartedEventWasMissed() {
        ConversationModel model = new ConversationModel();
        model.textDelta("a1", "abc");
        model.textDelta("a1", "def");
        ChatMessage assistant = model.message("a1");
        assertNotNull(assistant);
        assertEquals("abcdef", ((ChatMessage.TextBlock) assistant.blocks.get(0)).text);
    }

    @Test
    void appliesToolLifecycle() {
        ConversationModel model = new ConversationModel();
        model.toolInputStarted("a1", "call_1", "edit");
        model.toolInputDelta("a1", "call_1", "{\"path\":");
        model.toolInputDelta("a1", "call_1", "\"a.txt\"}");
        model.toolInputEnded("a1", "call_1", "{\"path\":\"a.txt\"}");
        ChatMessage message = model.message("a1");
        ChatMessage.ToolBlock tool = (ChatMessage.ToolBlock) message.blocks.get(0);
        assertEquals("streaming", tool.status);
        assertEquals("edit", tool.name);
        assertTrue(tool.input.contains("\"path\": \"a.txt\""));

        model.toolCalled("a1", "call_1", map("{\"path\":\"a.txt\"}"));
        assertEquals("running", tool.status);

        model.toolSuccess("a1", "call_1", List.of(map("{\"type\":\"text\",\"text\":\"done\"}")));
        assertEquals("completed", tool.status);
        assertEquals("done", tool.output);

        model.toolInputStarted("a1", "call_2", "shell");
        model.toolFailed("a1", "call_2", "boom", List.of(map("{\"type\":\"text\",\"text\":\"err\"}")));
        ChatMessage.ToolBlock failed = (ChatMessage.ToolBlock) message.blocks.get(1);
        assertEquals("error", failed.status);
        assertEquals("boom", failed.error);
        assertEquals("err", failed.output);
    }

    @Test
    void reconcilesLoadedPageAndPrependsOlderWithoutDuplicates() {
        ConversationModel model = new ConversationModel();
        ChatMessage first = ChatMessage.parse(map("{\"id\":\"m2\",\"type\":\"user\",\"time\":{\"created\":2},\"text\":\"b\"}"));
        ChatMessage second = ChatMessage.parse(map("{\"id\":\"m3\",\"type\":\"user\",\"time\":{\"created\":3},\"text\":\"c\"}"));
        model.load(List.of(first, second));
        assertTrue(model.prepend(List.of(
                ChatMessage.parse(map("{\"id\":\"m1\",\"type\":\"user\",\"time\":{\"created\":1},\"text\":\"a\"}")),
                first)));
        assertEquals(List.of("m1", "m2", "m3"), model.messages().stream().map(m -> m.id).toList());
        assertFalse(model.prepend(List.of(first)));
    }

    @Test
    void keepsOptimisticUserMessageUntilServerPageConfirmsIt() {
        ConversationModel model = new ConversationModel();
        model.load(List.of(ChatMessage.parse(map("{\"id\":\"u0\",\"type\":\"user\",\"time\":{\"created\":1},\"text\":\"hello\"}"))));
        ChatMessage pending = model.optimisticUser("hello", List.of(new Attachment("a.png", "file:///a.png")));
        assertTrue(pending.pending);
        assertEquals(2, model.messages().size());

        // A page which predates the new send must not drop the optimistic message, and the older
        // identical text must not confirm it.
        model.load(List.of(ChatMessage.parse(map("{\"id\":\"u0\",\"type\":\"user\",\"time\":{\"created\":1},\"text\":\"hello\"}"))));
        assertEquals(2, model.messages().size());
        assertTrue(model.messages().get(1).pending);

        // Once the server returns the persisted message, it replaces the local placeholder.
        model.load(List.of(
                ChatMessage.parse(map("{\"id\":\"u0\",\"type\":\"user\",\"time\":{\"created\":1},\"text\":\"hello\"}")),
                ChatMessage.parse(map("{\"id\":\"u1\",\"type\":\"user\",\"time\":{\"created\":2},\"text\":\"hello\",\"files\":[{\"name\":\"a.png\"}]}"))));
        assertEquals(List.of("u0", "u1"), model.messages().stream().map(m -> m.id).toList());
        assertFalse(model.messages().get(1).pending);
    }

    @Test
    void removesOptimisticUserMessageOnFailure() {
        ConversationModel model = new ConversationModel();
        ChatMessage pending = model.optimisticUser("hello", List.of());
        model.remove(pending);
        assertTrue(model.isEmpty());
    }

    @Test
    void rendersBackgroundShellResultAsShellNotice() {
        String xml = "<background-result kind=\"shell\" id=\"sh_1\" state=\"completed\" "
                + "command=\"echo \"hi\"\">\n(no output, exit code 0)\n</background-result>";
        ChatMessage message = ChatMessage.parse(Map.of("id", "s1", "type", "synthetic", "time", Map.of("created", 1),
                "text", xml));
        assertTrue(message.visible());
        assertEquals("shell", message.backgroundKind);
        assertEquals("completed", message.backgroundState);
        assertEquals("echo \"hi\"", message.shellCommand);
        assertEquals("completed", message.shellState);
        assertEquals("(no output, exit code 0)", message.shellOutput);
        assertEquals("$ echo \"hi\" [completed]\n(no output, exit code 0)", message.noticeText());
    }

    @Test
    void parsesMultilineBackgroundShellCommandAndOutput() {
        String command = "[Console]::OutputEncoding = [System.Text.Encoding]::UTF8\n@'\n(async()=>{\n  console.log(\"hi\")\n})()\n'@ | node";
        String output = "hi\nmore lines";
        String xml = "<background-result kind=\"shell\" id=\"sh_2\" state=\"error\" command=\"" + command + "\">\n"
                + output + "\n</background-result>";
        ChatMessage message = ChatMessage.parse(Map.of("id", "s2", "type", "synthetic", "time", Map.of("created", 2),
                "text", xml));
        assertTrue(message.visible());
        assertEquals("shell", message.backgroundKind);
        assertEquals("error", message.backgroundState);
        assertEquals(command, message.shellCommand);
        assertEquals("error", message.shellState);
        assertEquals(output, message.shellOutput);
    }

    @Test
    void hidesSwitchedAndSuccessfulIdleMessages() {
        assertFalse(ChatMessage.parse(map("{\"id\":\"m1\",\"type\":\"agent-switched\",\"time\":{\"created\":1},\"agent\":\"plan\"}")).visible());
        assertFalse(ChatMessage.parse(map("{\"id\":\"m2\",\"type\":\"idle\",\"time\":{\"created\":1},\"outcome\":\"succeeded\"}")).visible());
        ChatMessage failed = ChatMessage.parse(map(
                "{\"id\":\"m3\",\"type\":\"idle\",\"time\":{\"created\":1},\"outcome\":\"failed\",\"error\":{\"type\":\"x\",\"message\":\"bad\"}}"));
        assertTrue(failed.visible());
        assertEquals("実行に失敗しました: bad", failed.noticeText());
    }
}
