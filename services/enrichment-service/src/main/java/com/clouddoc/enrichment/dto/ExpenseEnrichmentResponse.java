package com.clouddoc.enrichment.dto;

import com.clouddoc.contracts.events.ExpenseCategory;
import com.clouddoc.enrichment.entities.ExpenseEnrichmentStatus;

import java.time.Instant;
import java.util.UUID;

public record ExpenseEnrichmentResponse(
        UUID resultId,
        UUID documentId,
        ExpenseEnrichmentStatus status,
        ExpenseCategory category,
        String normalizedVendor,
        String summary,
        String modelId,
        Instant createdAt
) {
}
