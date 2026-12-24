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
                        FunctionTool.create(RetailToolsService.class, "checkSkuPriceAndMargin"),
                        FunctionTool.create(RetailToolsService.class, "searchStorePolicy"))
                .build();

        return new InMemoryRunner(agent);
    }
}
