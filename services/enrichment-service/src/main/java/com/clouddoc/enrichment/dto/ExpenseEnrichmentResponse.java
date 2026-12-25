package com.clouddoc.enrichment.dto;

import com.clouddoc.enrichment.entities.ExpenseCategory;

import java.time.Instant;
import java.util.UUID;

public record ExpenseEnrichmentResponse(
        UUID resultId,
        UUID documentId,
        ExpenseCategory category,
        String normalizedVendor,
        String summary,
        String modelId,
        Instant createdAt
) {
}
