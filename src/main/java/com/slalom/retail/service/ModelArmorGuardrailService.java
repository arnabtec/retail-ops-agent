package com.slalom.retail.service;

import com.google.cloud.modelarmor.v1.DataItem;
import com.google.cloud.modelarmor.v1.FilterMatchState;
import com.google.cloud.modelarmor.v1.ModelArmorClient;
import com.google.cloud.modelarmor.v1.ModelArmorSettings;
import com.google.cloud.modelarmor.v1.SanitizeModelResponseRequest;
import com.google.cloud.modelarmor.v1.SanitizeModelResponseResponse;
import com.google.cloud.modelarmor.v1.SanitizeUserPromptRequest;
import com.google.cloud.modelarmor.v1.SanitizeUserPromptResponse;
import com.google.cloud.modelarmor.v1.TemplateName;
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
