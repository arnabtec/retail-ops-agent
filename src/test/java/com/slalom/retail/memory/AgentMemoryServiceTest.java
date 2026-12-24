package com.slalom.retail.memory;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AgentMemoryServiceTest {

    @Test
    void buildsShortAndLongTermMemoryContext() {
        AgentMemoryService service = new AgentMemoryService(
                "test-project",
                false,
                10);

        service.rememberTurn("manager-1", "session-1", "user", "My preferred unit is pounds.");
        LongTermMemory memory = service.saveLongTermMemory(
                "manager-1",
                "preference",
                "unit",
                "pounds",
                "explicit_test",
                1.0);

        String context = service.buildMemoryContext("manager-1", "session-1");

        assertTrue(context.contains("pounds"));
        assertTrue(context.toLowerCase().contains("recent conversation"));
        assertTrue(context.contains("never use memory"));
        assertTrue(service.deleteLongTermMemory("manager-1", memory.id()));
        assertFalse(service.deleteLongTermMemory("manager-1", "missing"));
    }

    @Test
    void keepsShortTermMemoryWindowScopedByUserAndSession() {
        AgentMemoryStore store = new InMemoryAgentMemoryStore();

        store.saveShortTermMessage(
                "manager-1",
                "session-1",
                new ShortTermMessage("user", "first", java.time.Instant.now()));
        store.saveShortTermMessage(
                "manager-1",
                "session-2",
                new ShortTermMessage("user", "different-session", java.time.Instant.now()));

        assertEquals(
                1,
                store.getShortTermMessages("manager-1", "session-1", 10).size());
        assertEquals(
                1,
                store.getShortTermMessages("manager-1", "session-2", 10).size());
        assertTrue(store.getShortTermMessages("manager-2", "session-1", 10).isEmpty());
    }
}
