package com.slalom.retail.controller;

import com.slalom.retail.memory.AgentMemoryService;
import com.slalom.retail.memory.LongTermMemory;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/memory")
public class AgentMemoryController {

    private final AgentMemoryService memoryService;

    public AgentMemoryController(AgentMemoryService memoryService) {
        this.memoryService = memoryService;
    }

    @PostMapping("/long-term")
    public LongTermMemory saveLongTermMemory(
            @RequestBody Map<String, Object> payload) {
        String userId = String.valueOf(payload.getOrDefault("userId", "store-mgr-01"));
        String memoryType = String.valueOf(payload.getOrDefault("memoryType", "preference"));
        String key = String.valueOf(payload.getOrDefault("key", ""));
        String value = String.valueOf(payload.getOrDefault("value", ""));
        String source = String.valueOf(payload.getOrDefault("source", "explicit_user_input"));
        double confidence = payload.containsKey("confidence")
                ? Double.parseDouble(String.valueOf(payload.get("confidence")))
                : 1.0;

        if (key.isBlank() || value.isBlank()) {
            throw new IllegalArgumentException("key and value are required");
        }

        return memoryService.saveLongTermMemory(
                userId,
                memoryType,
                key,
                value,
                source,
                confidence);
    }

    @GetMapping("/long-term")
    public List<LongTermMemory> getLongTermMemories(
            @RequestParam(defaultValue = "store-mgr-01") String userId,
            @RequestParam(defaultValue = "20") int limit) {
        return memoryService.getLongTermMemories(userId, Math.max(1, Math.min(limit, 100)));
    }

    @DeleteMapping("/long-term/{memoryId}")
    public Map<String, Boolean> deleteLongTermMemory(
            @PathVariable String memoryId,
            @RequestParam(defaultValue = "store-mgr-01") String userId) {
        return Map.of("deleted", memoryService.deleteLongTermMemory(userId, memoryId));
    }
}
