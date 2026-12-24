# Dollar General Retail Pricing Microservice

This project demonstrates a hybrid retail operations pricing architecture:

- **Deterministic pricing** is enforced by strongly typed Java methods backed by BigQuery. Margin-floor decisions are never left to the language model.
- **Non-deterministic orchestration** uses Google ADK for Java and Gemini to interpret natural-language requests and call the deterministic tools.
- **Security** uses Google Cloud Model Armor to validate both user prompts and generated responses.

The service exposes a Spring Boot REST API that retail managers can use to check SKU prices, evaluate proposed markdowns, and retrieve store policy information.

## Architecture

For detailed component and sequence diagrams, see [architecture-diagrams.md](architecture-diagrams.md).
For the editable Draw.io version, open [retail-ops-agent.drawio](retail-ops-agent.drawio).

```text
Retail Manager
      |
      v
POST /api/v1/assistant/chat
      |
      v
Spring Boot AgentChatController
      |
      +--> Model Armor prompt guardrail
      |
      v
Google ADK InMemoryRunner
      |
      +--> Deterministic BigQuery SKU and margin tool
      |
      +--> Non-deterministic Gemini orchestration
      |
      +--> Vertex AI Search policy tool
      |
      v
Model Armor response guardrail
      |
      v
JSON assistant response
```

## Project Structure

```text
retail-ops-agent-java/
├── pom.xml
├── Dockerfile
├── README.md
└── src/
    ├── main/
    │   ├── java/com/slalom/retail/
    │   │   ├── RetailOpsApplication.java
    │   │   ├── config/
    │   │   │   └── RetailAgentConfig.java
    │   │   ├── service/
    │   │   │   ├── ModelArmorGuardrailService.java
    │   │   │   └── RetailToolsService.java
    │   │   └── controller/
    │   │       └── AgentChatController.java
    │   └── resources/
    │       └── application.properties
    └── test/
        └── java/com/slalom/retail/service/
            └── RetailToolsServiceTest.java
```

## How It Works

### 1. Receive a chat request

The client sends a prompt and optional user ID to `POST /api/v1/assistant/chat`.

Example:

```json
{
  "userId": "store-mgr-01",
  "message": "Is a $9.99 markdown approved for SKU-1001?"
}
```

### 2. Apply the prompt guardrail

`ModelArmorGuardrailService` sends the input prompt to a Google Cloud Model Armor template.

- Safe prompts continue to the agent.
- Unsafe prompts are blocked before reaching Gemini or project tools.

### 3. Let Gemini orchestrate the request

Google ADK invokes Gemini with the user's natural-language request and exposes two tools:

- `checkSkuPriceAndMargin`
- `searchStorePolicy`

Gemini decides which tool to call and formats the final response, but it does not decide whether a markdown violates a margin floor.

### 4. Execute deterministic pricing logic

`RetailToolsService.checkSkuPriceAndMargin` queries the `retail_ops.sku_pricing` BigQuery table for:

- Current price
- Minimum margin price
- Competitor price
- Store stock quantity
- Product information

For a proposed markdown, the service applies this rule:

```text
approved = proposedMarkdownPrice >= minMarginPrice
```

Any value below the minimum margin price is rejected regardless of what the language model suggests.

### 5. Search store policy documents

When the question concerns policy or procedures, `RetailToolsService.searchStorePolicy` uses Vertex AI Search to retrieve relevant document excerpts.

### 6. Apply the response guardrail

`ModelArmorGuardrailService` evaluates Gemini's final response. Unsafe or disallowed output is replaced with a fixed security response.

## Requirements

- Java 21
- Maven 3.9 or later
- Google Cloud project
- Application Default Credentials
- BigQuery access
- Vertex AI Search access
- Model Armor access
- Gemini/Google ADK access

## Google Cloud Configuration

The service reads these environment variables:

| Variable | Default | Purpose |
|---|---|---|
| `GCP_PROJECT_ID` | `local-project` | Google Cloud project ID |
| `GCP_LOCATION` | `us-central1` | Model Armor location |
| `MODEL_ARMOR_TEMPLATE` | `retail-guardrail-template` | Model Armor template ID |
| `VERTEX_SEARCH_DATASTORE_ID` | `retail-policies-ds` | Vertex AI Search data store |

Configure credentials locally:

```powershell
gcloud auth application-default login
gcloud config set project YOUR_PROJECT_ID
```

Set the application variables:

```powershell
$env:GCP_PROJECT_ID="YOUR_PROJECT_ID"
$env:GCP_LOCATION="us-central1"
$env:MODEL_ARMOR_TEMPLATE="retail-guardrail-template"
$env:VERTEX_SEARCH_DATASTORE_ID="retail-policies-ds"
```

## BigQuery Dataset

The deterministic tool queries this table:

```sql
retail_ops.sku_pricing
```

Expected columns:

| Column | Type |
|---|---|
| `sku_id` | STRING |
| `product_name` | STRING |
| `current_price` | FLOAT64 |
| `min_margin_price` | FLOAT64 |
| `competitor_price` | FLOAT64 |
| `store_stock_qty` | INTEGER |

Example setup:

```sql
CREATE SCHEMA IF NOT EXISTS `retail_ops`;

CREATE TABLE IF NOT EXISTS `retail_ops.sku_pricing`
(
  sku_id STRING,
  product_name STRING,
  current_price FLOAT64,
  min_margin_price FLOAT64,
  competitor_price FLOAT64,
  store_stock_qty INTEGER
);
```

## Run Locally

Build the project:

```powershell
cd retail-ops-agent-java
mvn clean package
```

Run deterministic tests:

```powershell
mvn test
```

Start the Spring Boot application:

```powershell
mvn spring-boot:run
```

The API will listen on `http://localhost:8080`.

## Agent Memory

The service implements two memory tiers:

- **Short-term memory**: recent conversation turns for a specific user and session.
- **Long-term memory**: durable facts and preferences stored per user.

By default, memory uses an in-process store so the project works locally without GCP credentials. Set `GCP_FIRESTORE_ENABLED=true` to persist memory in Google Cloud Firestore.

### Firestore data model

Short-term messages:

```text
agent_short_term_memory/{userId}/sessions/{sessionId}/messages/{messageId}
  role
  content
  timestamp
```

Long-term memories:

```text
agent_long_term_memory/{memoryId}
  userId
  memoryType
  key
  value
  source
  confidence
  updatedAt
```

Enable Firestore:

```powershell
$env:GCP_PROJECT_ID="YOUR_PROJECT_ID"
$env:GCP_FIRESTORE_ENABLED="true"
$env:GCP_SHORT_TERM_WINDOW="10"
```

Memory context is returned to the model as untrusted contextual data. It must never modify pricing rules or override deterministic BigQuery margin-floor decisions.

### Save a long-term memory

```powershell
$body = @{
  userId = "store-mgr-01"
  memoryType = "preference"
  key = "measurementUnit"
  value = "Use pounds"
  source = "explicit_user_input"
  confidence = 1.0
} | ConvertTo-Json

Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/memory/long-term" `
  -Method Post `
  -ContentType "application/json" `
  -Body $body
```

### Read memories

```powershell
Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/memory/long-term?userId=store-mgr-01&limit=20"
```

### Delete a memory

```powershell
Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/memory/long-term/MEMORY_ID?userId=store-mgr-01" `
  -Method Delete
```

## REST API

### Chat

```http
POST /api/v1/assistant/chat
Content-Type: application/json
```

Request:

```json
{
  "userId": "store-mgr-01",
  "message": "Check whether $9.99 is a valid markdown for SKU-1001."
}
```

Example request:

```powershell
$body = @{
  userId = "store-mgr-01"
  message = "Check whether `$9.99 is a valid markdown for SKU-1001."
} | ConvertTo-Json

Invoke-RestMethod `
  -Uri "http://localhost:8080/api/v1/assistant/chat" `
  -Method Post `
  -ContentType "application/json" `
  -Body $body
```

Response:

```json
{
  "reply": "The proposed markdown is rejected because it is below the minimum margin floor."
}
```

## Deterministic Tool Example

The margin-floor result is independent of Gemini:

```text
Current price: $12.99
Minimum margin price: $10.00

$9.99 proposed markdown
Result: REJECTED

$10.00 proposed markdown
Result: APPROVED

$11.00 proposed markdown
Result: APPROVED
```

## Docker

Build the image:

```powershell
docker build -t retail-ops-agent:1.0.0 .
```

Run the container:

```powershell
docker run --rm -p 8080:8080 `
  -e GCP_PROJECT_ID="YOUR_PROJECT_ID" `
  -e GOOGLE_APPLICATION_CREDENTIALS="/credentials/service-account.json" `
  -v "${PWD}/credentials:/credentials:ro" `
  retail-ops-agent:1.0.0
```

For Google Cloud Run, use the project workload identity or attached service account rather than embedding a service-account key.

## Testing

The current unit tests verify the core deterministic margin-floor behavior:

- Markdown equal to the margin floor is approved.
- Markdown below the margin floor is rejected.

Run all tests:

```powershell
mvn test
```

Cloud integration tests should be isolated from unit tests and use a test BigQuery dataset, Vertex AI Search data store, and Model Armor template.

## Cloud Run Deployment

A typical deployment flow is:

```powershell
$ProjectId="YOUR_PROJECT_ID"
$Region="us-central1"
$Service="retail-ops-agent"

gcloud builds submit --tag "$Region-docker.pkg.dev/$ProjectId/retail/$Service:1.0.0"

gcloud run deploy $Service `
  --image "$Region-docker.pkg.dev/$ProjectId/retail/$Service:1.0.0" `
  --region $Region `
  --platform managed `
  --allow-unauthenticated `
  --set-env-vars "GCP_PROJECT_ID=$ProjectId,GCP_LOCATION=$Region,MODEL_ARMOR_TEMPLATE=retail-guardrail-template,VERTEX_SEARCH_DATASTORE_ID=retail-policies-ds"
```

Remove `--allow-unauthenticated` for production and configure Cloud Run authentication and enterprise identity controls.

## Observability

For production, extend the implementation with:

- OpenTelemetry tracing
- Structured application logs
- Request/response metadata
- Guardrail decisions
- Deterministic tool invocation counts
- Model latency and token usage
- BigQuery and Vertex AI Search latency
- Alerts for Model Armor blocks and rejected markdown attempts

## Security Considerations

- Never return or log raw credentials.
- Use Workload Identity or a Cloud Run service account.
- Restrict the service account to required BigQuery, Vertex AI Search, and Model Armor permissions.
- Do not allow Gemini to change a deterministic margin-floor result.
- Authenticate the REST endpoint in production.
- Validate request size and user/session identity at the API boundary.
- Review and tune Model Armor templates for the supported retail use cases.
