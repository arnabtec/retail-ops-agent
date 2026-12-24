
---
name: doller-general-pricing-microservice
description: Create a project for implementing pricing microservice
Best of Both Worlds: You can explain to retail clients how core deterministic pricing rules stay encapsulated inside strongly typed Java Spring Boot services (testable with JUnit/Mockito, traced via OpenTelemetry), while Google ADK for Java handles natural-language orchestration and Model Armor enforces security at the API boundary.

---

--- Enterprise Java Project Structure (Maven + Spring Boot)
retail-ops-agent-java/
├── pom.xml
├── Dockerfile
└── src/main/java/com/slalom/retail/
    ├── RetailOpsApplication.java
    ├── config/
    │   └── RetailAgentConfig.java
    ├── service/
    │   ├── ModelArmorGuardrailService.java
    │   └── RetailToolsService.java
    └── controller/
        └── AgentChatController.java


---Maven Dependencies (pom.xml)
<project xmlns="http://apache.org"
         xmlns:xsi="http://w3.org"
         xsi:schemaLocation="http://apache.org http://apache.org">
    <modelVersion>4.0.0</modelVersion>
    <groupId>com.slalom.retail</groupId>
    <artifactId>retail-ops-agent</artifactId>
    <version>1.0.0</version>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.4.1</version>
    </parent>

    <properties>
        <java.version>21</java.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <!-- Google ADK for Java -->
        <dependency>
            <groupId>com.google.adk</groupId>
            <artifactId>google-adk</artifactId>
            <version>0.1.0</version>
        </dependency>
        <!-- GCP BigQuery, Vertex AI Search & Model Armor Java SDKs -->
        <dependency>
            <groupId>com.google.cloud</groupId>
            <artifactId>google-cloud-bigquery</artifactId>
            <version>2.45.0</version>
        </dependency>
        <dependency>
            <groupId>com.google.cloud</groupId>
            <artifactId>google-cloud-discoveryengine</artifactId>
            <version>0.58.0</version>
        </dependency>
        <dependency>
            <groupId>com.google.cloud</groupId>
            <artifactId>google-cloud-modelarmor</artifactId>
            <version>0.4.0</version>
        </dependency>
    </dependencies>
</project>

---ModelArmorGuardrailService.java (Inline Prompt & Response Guardrails)
package com.slalom.retail.service;

import com.google.cloud.modelarmor.v1.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class ModelArmorGuardrailService {

    private final ModelArmorClient armorClient;
    private final String templateName;

    public ModelArmorGuardrailService(
            @Value("${gcp.project-id}") String projectId,
            @Value("${gcp.location:us-central1}") String location,
            @Value("${gcp.model-armor.template:retail-guardrail-template}") String templateId) throws Exception {
        ModelArmorSettings settings = ModelArmorSettings.newBuilder()
                .setEndpoint("modelarmor." + location + ".rep.googleapis.com:443")
                .build();
        this.armorClient = ModelArmorClient.create(settings);
        this.templateName = TemplateName.of(projectId, location, templateId).toString();
    }

    public boolean isPromptSafe(String promptText) {
        SanitizeUserPromptRequest request = SanitizeUserPromptRequest.newBuilder()
                .setName(templateName)
                .setUserPromptData(DataItem.newBuilder().setText(promptText).build())
                .build();
        SanitizeUserPromptResponse response = armorClient.sanitizeUserPrompt(request);
        return response.getSanitizationResult().getFilterMatchState() != FilterMatchState.MATCH_FOUND;
    }

    public boolean isResponseSafe(String responseText) {
        SanitizeModelResponseRequest request = SanitizeModelResponseRequest.newBuilder()
                .setName(templateName)
                .setModelResponseData(DataItem.newBuilder().setText(responseText).build())
                .build();
        SanitizeModelResponseResponse response = armorClient.sanitizeModelResponse(request);
        return response.getSanitizationResult().getFilterMatchState() != FilterMatchState.MATCH_FOUND;
    }
}

---RetailToolsService.java (Deterministic BigQuery Pricing + Vertex AI Search Tools)

package com.slalom.retail.service;

import com.google.adk.tools.Annotations.Schema;
import com.google.cloud.bigquery.*;
import com.google.cloud.discoveryengine.v1.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class RetailToolsService {

    private final BigQuery bigQuery;
    private final String projectId;
    private final String dataStoreId;

    public RetailToolsService(
            @Value("${gcp.project-id}") String projectId,
            @Value("${gcp.vertex-search.datastore-id:retail-policies-ds}") String dataStoreId) {
        this.bigQuery = BigQueryOptions.newBuilder().setProjectId(projectId).build().getService();
        this.projectId = projectId;
        this.dataStoreId = dataStoreId;
    }

    @Schema(description = "Looks up SKU pricing and inventory in BigQuery and validates proposed markdowns against deterministic margin floors.")
    public Map<String, Object> checkSkuPriceAndMargin(
            @Schema(name = "skuId", description = "Store SKU identifier, e.g. SKU-1001") String skuId,
            @Schema(name = "proposedMarkdownPrice", description = "Optional proposed markdown price (0 if just querying)") double proposedMarkdownPrice) throws InterruptedException {

        String sql = "SELECT sku_id, product_name, current_price, min_margin_price, competitor_price, store_stock_qty " +
                     "FROM `retail_ops.sku_pricing` WHERE UPPER(sku_id) = UPPER(@skuId) LIMIT 1";

        QueryJobConfiguration queryConfig = QueryJobConfiguration.newBuilder(sql)
                .addNamedParameter("skuId", QueryParameterValue.string(skuId.trim()))
                .build();

        TableResult result = bigQuery.query(queryConfig);
        Iterator<FieldValueList> iterator = result.iterateAll().iterator();

        if (!iterator.hasNext()) {
            return Map.of("status", "NOT_FOUND", "message", "SKU " + skuId + " not found.");
        }

        FieldValueList row = iterator.next();
        double currentPrice = row.get("current_price").getDoubleValue();
        double minMarginPrice = row.get("min_margin_price").getDoubleValue();

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("skuId", row.get("sku_id").getStringValue());
        response.put("productName", row.get("product_name").getStringValue());
        response.put("currentPrice", currentPrice);
        response.put("minMarginPrice", minMarginPrice);
        response.put("competitorPrice", row.get("competitor_price").getDoubleValue());
        response.put("storeStockQty", row.get("store_stock_qty").getLongValue());

        if (proposedMarkdownPrice > 0) {
            boolean approved = proposedMarkdownPrice >= minMarginPrice;
            response.put("markdownApproved", approved);
            response.put("policyReason", approved
                    ? String.format("APPROVED: $%.2f meets minimum margin floor of $%.2f.", proposedMarkdownPrice, minMarginPrice)
                    : String.format("REJECTED: $%.2f violates minimum margin floor of $%.2f.", proposedMarkdownPrice, minMarginPrice));
        }
        return response;
    }

    @Schema(description = "Searches store policy PDFs and markdown SOPs using Vertex AI Search.")
    public Map<String, Object> searchStorePolicy(
            @Schema(name = "question", description = "Store policy or markdown procedure question") String question) throws Exception {

        try (SearchServiceClient searchClient = SearchServiceClient.create()) {
            String servingConfig = ServingConfigName.formatProjectLocationCollectionDataStoreServingConfigName(
                    projectId, "global", "default_collection", dataStoreId, "default_search");

            SearchRequest request = SearchRequest.newBuilder()
                    .setServingConfig(servingConfig)
                    .setQuery(question)
                    .setPageSize(3)
                    .build();

            List<String> snippets = new ArrayList<>();
            for (SearchResponse.SearchResult res : searchClient.search(request).iterateAll()) {
                snippets.add(res.getDocument().getDerivedStructData().toString());
            }
            return Map.of("status", "OK", "results", snippets);
        }
    }
}

---RetailAgentConfig.java & AgentChatController.java (ADK Agent + REST Endpoint)
package com.slalom.retail.config;

import com.google.adk.agents.LlmAgent;
import com.google.adk.runner.InMemoryRunner;
import com.google.adk.tools.FunctionTool;
import com.slalom.retail.service.RetailToolsService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RetailAgentConfig {

    @Bean
    public InMemoryRunner retailAgentRunner(RetailToolsService toolsService) throws NoSuchMethodException {
        LlmAgent agent = LlmAgent.builder()
                .name("retail_store_pricing_assistant")
                .model("gemini-2.5-flash")
                .description("Enterprise Retail Store Operations & Pricing Assistant")
                .instruction("Use checkSkuPriceAndMargin for all SKU prices and markdown checks. " +
                             "Never override a deterministic margin floor rejection. " +
                             "Use searchStorePolicy for SOPs and return rules.")
                .tools(
                        FunctionTool.create(toolsService, "checkSkuPriceAndMargin"),
                        FunctionTool.create(toolsService, "searchStorePolicy")
                )
                .build();

        return new InMemoryRunner(agent);
    }
}


--- Controller AgentChatController 
package com.slalom.retail.controller;

import com.google.adk.events.Event;
import com.google.adk.runner.InMemoryRunner;
import com.google.adk.sessions.Session;
import com.google.genai.types.Content;
import com.google.genai.types.Part;
import com.slalom.retail.service.ModelArmorGuardrailService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/assistant")
public class AgentChatController {

    private final InMemoryRunner runner;
    private final ModelArmorGuardrailService armorService;

    public AgentChatController(InMemoryRunner runner, ModelArmorGuardrailService armorService) {
        this.runner = runner;
        this.armorService = armorService;
    }

    @PostMapping("/chat")
    public Map<String, String> chat(@RequestBody Map<String, String> payload) {
        String userId = payload.getOrDefault("userId", "store-mgr-01");
        String message = payload.getOrDefault("message", "");

        if (!armorService.isPromptSafe(message)) {
            return Map.of("reply", "Blocked by Model Armor security guardrail.");
        }

        Session session = runner.sessionService().createSession("retail_store_pricing_assistant", userId).blockingGet();
        Content userMsg = Content.fromParts(Part.fromText(message));

        StringBuilder reply = new StringBuilder();
        for (Event event : runner.runAsync(userId, session.id(), userMsg).blockingIterable()) {
            if (event.finalResponse() && event.content().isPresent()) {
                reply.append(event.content().get().text());
            }
        }

        String finalText = reply.toString();
        if (!armorService.isResponseSafe(finalText)) {
            return Map.of("reply", "Response filtered by Model Armor outbound policy.");
        }
        return Map.of("reply", finalText);
    }
}

 --- Multi-Stage Java Dockerfile for Cloud Run
 FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
RUN mvn dependency:go-offline
COPY src ./src
RUN mvn clean package -DskipTests

FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --from=build /app/target/retail-ops-agent-1.0.0.jar app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
