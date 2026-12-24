package com.slalom.retail.memory;

import java.time.Instant;

public record LongTermMemory(
        String id,
        String memoryType,
        String key,
        String value,
        String source,
        double confidence,
        Instant updatedAt) {
}
