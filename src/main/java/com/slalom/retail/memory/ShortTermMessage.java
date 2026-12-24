package com.slalom.retail.memory;

import java.time.Instant;

public record ShortTermMessage(
        String role,
        String content,
        Instant timestamp) {
}
