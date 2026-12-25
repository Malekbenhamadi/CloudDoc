package com.clouddoc.contracts.events;

import java.time.Instant;
import java.util.UUID;

public record ExpenseEnrichmentStatusChangedEvent(
        String eventType,
        UUID eventId,
        UUID requestEventId,
        UUID resultId,
        UUID processingJobId,
        UUID documentId,
        UUID companyId,
        String status,
        String category,
        Instant changedAt
) {

    public static final String EXPENSE_ENRICHMENT_STATUS_CHANGED = "EXPENSE_ENRICHMENT_STATUS_CHANGED";
    public static final String COMPLETED = "COMPLETED";
    public static final String FAILED = "FAILED";
}
