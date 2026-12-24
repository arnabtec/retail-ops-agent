# Retail Operations Agent - System Diagrams

## System Component Diagram

```mermaid
flowchart LR
    Client["Retail Manager / API Client"]

    subgraph Runtime["Spring Boot Application"]
        Chat["AgentChatController<br/>POST /api/v1/assistant/chat"]
        MemoryAPI["AgentMemoryController<br/>/api/v1/memory/long-term"]

        Agent["RetailAgentConfig<br/>Google ADK LlmAgent"]
        Runner["InMemoryRunner"]

        Armor["ModelArmorGuardrailService"]
        Memory["AgentMemoryService"]
        Tools["RetailToolsService"]

        subgraph Stores["Agent Memory Store"]
            InMemory["InMemoryAgentMemoryStore<br/>Default"]
            Firestore["FirestoreAgentMemoryStore<br/>Optional"]
        end
    end

    subgraph GCP["Google Cloud"]
        Gemini["Gemini 2.5 Flash"]
        ModelArmor["Model Armor"]
        BigQuery["BigQuery<br/>retail_ops.sku_pricing"]
        Search["Vertex AI Search<br/>Store policy data store"]
        FirestoreCloud["Cloud Firestore"]
    end

    ADC["Application Default Credentials"]

    Client --> Chat
    Client --> MemoryAPI

    Chat --> Armor
    Chat --> Memory
    Chat --> Runner
    Runner --> Agent
    Agent --> Gemini
    Agent --> Tools

    Tools --> BigQuery
    Tools --> Search
    Armor --> ModelArmor

    Memory --> InMemory
    Memory --> Firestore
    MemoryAPI --> Memory
    Firestore --> FirestoreCloud

    Runtime -. uses .-> ADC
    ADC -. authenticates .-> GCP
```

## Chat and Pricing Sequence Diagram

```mermaid
sequenceDiagram
    actor Manager as Retail Manager
    participant Chat as AgentChatController
    participant Armor as ModelArmorGuardrailService
    participant Memory as AgentMemoryService
    participant ADK as Google ADK InMemoryRunner
    participant LLM as Gemini 2.5 Flash
    participant Tools as RetailToolsService
    participant BQ as BigQuery
    participant Search as Vertex AI Search

    Manager->>Chat: POST /api/v1/assistant/chat
    Chat->>Armor: isPromptSafe(message)
    Armor-->>Chat: Prompt safety result

    alt Prompt is unsafe
        Chat-->>Manager: Blocked by Model Armor security guardrail
    else Prompt is safe
        Chat->>Memory: rememberTurn(user, session, user message)
        Chat->>Memory: buildMemoryContext(user, session)
        Memory-->>Chat: Short-term and long-term context

        Chat->>ADK: createSession and run agent
        ADK->>LLM: Prompt plus untrusted memory context
        LLM-->>ADK: Tool choice or final response

        opt Pricing or inventory request
            ADK->>Tools: checkSkuPriceAndMargin(skuId, markdownPrice)
            Tools->>BQ: Query retail_ops.sku_pricing
            BQ-->>Tools: SKU, prices, inventory, margin floor
            Tools-->>ADK: SKU data and deterministic approval/rejection
            ADK->>LLM: Tool result
        end

        opt Store policy request
            ADK->>Tools: searchStorePolicy(question)
            Tools->>Search: Search store policy data store
            Search-->>Tools: Relevant document excerpts
            Tools-->>ADK: Search results
            ADK->>LLM: Tool result
        end

        LLM-->>ADK: Final assistant response
        ADK-->>Chat: Final response event
        Chat->>Armor: isResponseSafe(finalText)
        Armor-->>Chat: Response safety result

        alt Response is unsafe
            Chat->>Memory: remember filtered assistant response
            Chat-->>Manager: Response filtered by Model Armor outbound policy
        else Response is safe
            Chat->>Memory: remember assistant response
            Chat-->>Manager: JSON reply
        end
    end
```

## Long-Term Memory Sequence Diagram

```mermaid
sequenceDiagram
    actor Client as API Client
    participant API as AgentMemoryController
    participant Memory as AgentMemoryService
    participant Store as AgentMemoryStore
    participant FS as Cloud Firestore or In-Memory Store

    alt Save memory
        Client->>API: POST /api/v1/memory/long-term
        API->>Memory: saveLongTermMemory(...)
        Memory->>Store: saveLongTermMemory(...)
        Store->>FS: Persist memory with userId and metadata
        FS-->>Store: Saved memory
        Store-->>Memory: LongTermMemory
        Memory-->>API: LongTermMemory
        API-->>Client: Saved memory JSON
    else Read memories
        Client->>API: GET /api/v1/memory/long-term
        API->>Memory: getLongTermMemories(userId, limit)
        Memory->>Store: getLongTermMemories(userId, limit)
        Store->>FS: Query memories by userId
        FS-->>Store: Memory records
        Store-->>Memory: LongTermMemory list
        Memory-->>API: LongTermMemory list
        API-->>Client: Memory JSON list
    else Delete memory
        Client->>API: DELETE /api/v1/memory/long-term/{memoryId}
        API->>Memory: deleteLongTermMemory(userId, memoryId)
        Memory->>Store: deleteLongTermMemory(userId, memoryId)
        Store->>FS: Verify ownership and delete memory
        FS-->>Store: Deleted or not found
        Store-->>Memory: Deletion result
        Memory-->>API: Deletion result
        API-->>Client: {"deleted": true|false}
    end
```
