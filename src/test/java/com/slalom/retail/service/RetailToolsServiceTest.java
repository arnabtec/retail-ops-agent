package com.slalom.retail.service;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RetailToolsServiceTest {

    @Test
    void approvesMarkdownAtMarginFloor() {
        Map<String, Object> result = RetailToolsService.evaluateMarkdown(10.00, 10.00);

        assertTrue((Boolean) result.get("markdownApproved"));
        assertEquals("APPROVED: $10.00 meets minimum margin floor of $10.00.",
                result.get("policyReason"));
    }

    @Test
    void rejectsMarkdownBelowMarginFloor() {
        Map<String, Object> result = RetailToolsService.evaluateMarkdown(9.99, 10.00);

        assertFalse((Boolean) result.get("markdownApproved"));
        assertEquals("REJECTED: $9.99 violates minimum margin floor of $10.00.",
                result.get("policyReason"));
    }
}
