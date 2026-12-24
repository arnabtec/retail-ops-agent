package com.slalom.retail.memory;

import com.google.api.core.ApiFuture;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.FirestoreOptions;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QuerySnapshot;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;

public class FirestoreAgentMemoryStore implements AgentMemoryStore {

    private final Firestore firestore;

    public FirestoreAgentMemoryStore(String projectId) {
        this.firestore = FirestoreOptions.newBuilder()
                .setProjectId(projectId)
                .build()
                .getService();
    }

    @Override
    public void saveShortTermMessage(
            String userId,
            String sessionId,
            ShortTermMessage message) {
        try {
            firestore.collection("agent_short_term_memory")
                    .document(userId)
                    .collection("sessions")
                    .document(sessionId)
                    .collection("messages")
                    .document()
                    .set(Map.of(
                            "role", message.role(),
                            "content", message.content(),
                            "timestamp", message.timestamp().toString()))
                    .get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while saving short-term memory", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException("Unable to save short-term memory", exception);
        }
    }

    @Override
    public List<ShortTermMessage> getShortTermMessages(
            String userId,
            String sessionId,
            int messageLimit) {
        ApiFuture<QuerySnapshot> future = firestore
                .collection("agent_short_term_memory")
                .document(userId)
                .collection("sessions")
                .document(sessionId)
                .collection("messages")
                .orderBy("timestamp", Query.Direction.ASCENDING)
                .limitToLast(messageLimit)
                .get();

        List<ShortTermMessage> messages = new ArrayList<>();
        try {
            for (QueryDocumentSnapshot document : future.get().getDocuments()) {
                String timestamp = document.getString("timestamp");
                messages.add(new ShortTermMessage(
                        document.getString("role"),
                        document.getString("content"),
                        timestamp == null
                                ? Instant.EPOCH
                                : Instant.parse(timestamp)));
            }
            return messages;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while loading short-term memory", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException("Unable to load short-term memory", exception);
        }
    }

    @Override
    public LongTermMemory saveLongTermMemory(
            String userId,
            String memoryType,
            String key,
            String value,
            String source,
            double confidence) {
        String memoryId = UUID.randomUUID().toString();
        Instant updatedAt = Instant.now();
        try {
            firestore.collection("agent_long_term_memory")
                    .document(memoryId)
                    .set(Map.of(
                            "userId", userId,
                            "memoryType", memoryType,
                            "key", key,
                            "value", value,
                            "source", source,
                            "confidence", confidence,
                            "updatedAt", updatedAt.toString()))
                    .get();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while saving long-term memory", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException("Unable to save long-term memory", exception);
        }

        return new LongTermMemory(
                memoryId,
                memoryType,
                key,
                value,
                source,
                confidence,
                updatedAt);
    }

    @Override
    public List<LongTermMemory> getLongTermMemories(String userId, int limit) {
        ApiFuture<QuerySnapshot> future = firestore
                .collection("agent_long_term_memory")
                .whereEqualTo("userId", userId)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .limit(limit)
                .get();

        List<LongTermMemory> memories = new ArrayList<>();
        try {
            for (QueryDocumentSnapshot document : future.get().getDocuments()) {
                String updatedAt = document.getString("updatedAt");
                Double confidence = document.getDouble("confidence");
                memories.add(new LongTermMemory(
                        document.getId(),
                        document.getString("memoryType"),
                        document.getString("key"),
                        document.getString("value"),
                        document.getString("source"),
                        confidence == null ? 0.0 : confidence,
                        updatedAt == null
                                ? Instant.EPOCH
                                : Instant.parse(updatedAt)));
            }
            return memories;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while loading long-term memory", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException("Unable to load long-term memory", exception);
        }
    }

    @Override
    public boolean deleteLongTermMemory(String userId, String memoryId) {
        try {
            DocumentSnapshot document = firestore
                    .collection("agent_long_term_memory")
                    .document(memoryId)
                    .get()
                    .get();
            if (!document.exists() || !userId.equals(document.getString("userId"))) {
                return false;
            }
            firestore.collection("agent_long_term_memory")
                    .document(memoryId)
                    .delete()
                    .get();
            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while deleting long-term memory", exception);
        } catch (ExecutionException exception) {
            throw new IllegalStateException("Unable to delete long-term memory", exception);
        }
    }
}
