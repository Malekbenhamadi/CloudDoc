package com.clouddoc.enrichment.dto;

import com.clouddoc.enrichment.entities.ExpenseCategory;

public record ExpenseEnrichmentSuggestion(
        ExpenseCategory category,
        String normalizedVendor,
        String summary
) {
}
