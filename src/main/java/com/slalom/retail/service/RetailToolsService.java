package com.slalom.retail.service;

import com.google.adk.tools.Annotations.Schema;
import com.google.cloud.bigquery.BigQuery;
import com.google.cloud.bigquery.BigQueryOptions;
import com.google.cloud.bigquery.FieldValueList;
import com.google.cloud.bigquery.QueryJobConfiguration;
import com.google.cloud.bigquery.QueryParameterValue;
import com.google.cloud.bigquery.TableResult;
import com.google.cloud.discoveryengine.v1.SearchRequest;
import com.google.cloud.discoveryengine.v1.SearchResponse;
import com.google.cloud.discoveryengine.v1.SearchServiceClient;
import com.google.cloud.discoveryengine.v1.ServingConfigName;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class RetailToolsService {

    private static BigQuery bigQuery;
    private static String projectId;
    private static String dataStoreId;

    public RetailToolsService(
            @Value("${gcp.project-id}") String projectId,
            @Value("${gcp.vertex-search.datastore-id:retail-policies-ds}") String dataStoreId) {
        bigQuery = BigQueryOptions.newBuilder().setProjectId(projectId).build().getService();
        RetailToolsService.projectId = projectId;
        RetailToolsService.dataStoreId = dataStoreId;
    }

    @Schema(description = "Looks up SKU pricing and inventory in BigQuery and validates proposed markdowns against deterministic margin floors.")
    public static Map<String, Object> checkSkuPriceAndMargin(
            @Schema(name = "skuId", description = "Store SKU identifier, e.g. SKU-1001") String skuId,
            @Schema(name = "proposedMarkdownPrice", description = "Optional proposed markdown price (0 if just querying)") double proposedMarkdownPrice) throws InterruptedException {

        String sql = "SELECT sku_id, product_name, current_price, min_margin_price, competitor_price, store_stock_qty "
                + "FROM `retail_ops.sku_pricing` WHERE UPPER(sku_id) = UPPER(@skuId) LIMIT 1";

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
            response.putAll(evaluateMarkdown(proposedMarkdownPrice, minMarginPrice));
        }
        return response;
    }

    public static Map<String, Object> evaluateMarkdown(double proposedMarkdownPrice, double minMarginPrice) {
        boolean approved = proposedMarkdownPrice >= minMarginPrice;
        return Map.of(
                "markdownApproved", approved,
                "policyReason", approved
                        ? String.format("APPROVED: $%.2f meets minimum margin floor of $%.2f.", proposedMarkdownPrice, minMarginPrice)
                        : String.format("REJECTED: $%.2f violates minimum margin floor of $%.2f.", proposedMarkdownPrice, minMarginPrice));
    }

    @Schema(description = "Searches store policy PDFs and markdown SOPs using Vertex AI Search.")
    public static Map<String, Object> searchStorePolicy(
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
            for (SearchResponse.SearchResult result : searchClient.search(request).iterateAll()) {
                snippets.add(result.getDocument().getDerivedStructData().toString());
            }
            return Map.of("status", "OK", "results", snippets);
        }
    }
}
