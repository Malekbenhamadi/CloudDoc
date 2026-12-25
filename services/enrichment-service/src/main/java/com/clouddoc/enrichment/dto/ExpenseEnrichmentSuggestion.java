package com.clouddoc.enrichment.dto;

import com.clouddoc.contracts.events.ExpenseCategory;

public record ExpenseEnrichmentSuggestion(
        ExpenseCategory category,
        String normalizedVendor,
        String summary
) {
}
