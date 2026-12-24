package com.slalom.retail.memory;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public class InMemoryAgentMemoryStore implements AgentMemoryStore {

    private final Map<String, Deque<ShortTermMessage>> shortTerm = new LinkedHashMap<>();
    private final Map<String, Map<String, LongTermMemory>> longTerm = new LinkedHashMap<>();

    @Override
    public synchronized void saveShortTermMessage(
            String userId,
            String sessionId,
            ShortTermMessage message) {
        String sessionKey = userId + ":" + sessionId;
        Deque<ShortTermMessage> messages = shortTerm.computeIfAbsent(
                sessionKey,
                ignored -> new ArrayDeque<>());
        messages.addLast(message);
        while (messages.size() > 100) {
            messages.removeFirst();
        }
    }

    @Override
    public synchronized List<ShortTermMessage> getShortTermMessages(
            String userId,
            String sessionId,
            int messageLimit) {
        Deque<ShortTermMessage> messages = shortTerm.get(userId + ":" + sessionId);
        if (messages == null || messages.isEmpty()) {
            return List.of();
        }

        List<ShortTermMessage> result = new ArrayList<>(messages);
        int fromIndex = Math.max(0, result.size() - messageLimit);
        return List.copyOf(result.subList(fromIndex, result.size()));
    }

    @Override
    public synchronized LongTermMemory saveLongTermMemory(
            String userId,
            String memoryType,
            String key,
            String value,
            String source,
            double confidence) {
        String memoryId = UUID.randomUUID().toString();
        LongTermMemory memory = new LongTermMemory(
                memoryId,
                memoryType,
                key,
                value,
                source,
                confidence,
                Instant.now());
        longTerm.computeIfAbsent(userId, ignored -> new LinkedHashMap<>())
                .put(memoryId, memory);
        return memory;
    }

    @Override
    public synchronized List<LongTermMemory> getLongTermMemories(String userId, int limit) {
        Map<String, LongTermMemory> memories = longTerm.get(userId);
        if (memories == null || memories.isEmpty()) {
            return List.of();
        }

        return memories.values().stream()
                .sorted(Comparator.comparing(LongTermMemory::updatedAt).reversed())
                .limit(limit)
                .toList();
    }

    @Override
    public synchronized boolean deleteLongTermMemory(String userId, String memoryId) {
        Map<String, LongTermMemory> memories = longTerm.get(userId);
        return memories != null && memories.remove(memoryId) != null;
    }
}
