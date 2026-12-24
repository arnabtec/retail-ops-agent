package com.slalom.retail.controller;

import com.google.adk.events.Event;
import com.google.adk.runner.InMemoryRunner;
import com.google.adk.sessions.Session;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import com.slalom.retail.memory.AgentMemoryService;
import com.slalom.retail.service.ModelArmorGuardrailService;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/assistant")
public class AgentChatController {

    private final InMemoryRunner runner;
    private final ModelArmorGuardrailService armorService;
    private final AgentMemoryService memoryService;

    public AgentChatController(
            InMemoryRunner runner,
            ModelArmorGuardrailService armorService,
            AgentMemoryService memoryService) {
        this.runner = runner;
        this.armorService = armorService;
        this.memoryService = memoryService;
    }

    @PostMapping("/chat")
    public Map<String, String> chat(@RequestBody Map<String, String> payload) {
        String userId = payload.getOrDefault("userId", "store-mgr-01");
        String message = payload.getOrDefault("message", "");
        String sessionId = payload.getOrDefault("sessionId", "default");

        if (!armorService.isPromptSafe(message)) {
            return Map.of("reply", "Blocked by Model Armor security guardrail.");
        }

        memoryService.rememberTurn(userId, sessionId, "user", message);
        String memoryContext = memoryService.buildMemoryContext(userId, sessionId);
        Session session = runner.sessionService()
                .createSession("retail_store_pricing_assistant", userId)
                .blockingGet();
        Content userMessage = Content.fromParts(
                Part.fromText(message + memoryContext));

        StringBuilder reply = new StringBuilder();
        for (Event event : runner.runAsync(userId, session.id(), userMessage).blockingIterable()) {
            if (event.finalResponse() && event.content().isPresent()) {
                reply.append(event.content().get().text());
            }
        }

        String finalText = reply.toString();
        if (!armorService.isResponseSafe(finalText)) {
            memoryService.rememberTurn(
                    userId,
                    sessionId,
                    "assistant",
                    "Response filtered by Model Armor outbound policy.");
            return Map.of("reply", "Response filtered by Model Armor outbound policy.");
        }
        memoryService.rememberTurn(userId, sessionId, "assistant", finalText);
        return Map.of("reply", finalText);
    }
}
