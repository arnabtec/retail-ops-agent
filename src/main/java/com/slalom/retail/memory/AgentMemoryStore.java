package com.slalom.retail.memory;

import java.util.List;

public interface AgentMemoryStore {

    void saveShortTermMessage(String userId, String sessionId, ShortTermMessage message);

    List<ShortTermMessage> getShortTermMessages(
            String userId,
            String sessionId,
            int messageLimit);

    LongTermMemory saveLongTermMemory(
            String userId,
            String memoryType,
            String key,
            String value,
            String source,
            double confidence);

    List<LongTermMemory> getLongTermMemories(String userId, int limit);

    boolean deleteLongTermMemory(String userId, String memoryId);
}
