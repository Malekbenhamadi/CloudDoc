package com.clouddoc.enrichment.clients;

import com.clouddoc.enrichment.entities.ExpenseCategory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BedrockExpenseEnricherTests {

    private final BedrockExpenseEnricher enricher =
            new BedrockExpenseEnricher(null, new ObjectMapper(), "test-model");

    @Test
    void parsesOnlyTheExpectedStructuredSuggestion() {
        var suggestion = enricher.parseSuggestion("""
                {"category":"software","normalizedVendor":"Example Inc.","summary":"Cloud subscription"}
                """);

        assertEquals(ExpenseCategory.SOFTWARE, suggestion.category());
        assertEquals("Example Inc.", suggestion.normalizedVendor());
        assertEquals("Cloud subscription", suggestion.summary());
    }

    @Test
    void rejectsResponsesThatIncludeFinancialValuesOrUnsupportedCategories() {
        assertThrows(IllegalStateException.class, () -> enricher.parseSuggestion("""
                {"category":"SOFTWARE","normalizedVendor":"Example Inc.","summary":"Cloud subscription","total":"1.00"}
                """));
        assertThrows(IllegalStateException.class, () -> enricher.parseSuggestion("""
                {"category":"UNCATEGORIZED","normalizedVendor":"Example Inc.","summary":"Cloud subscription"}
                """));
    }
}
