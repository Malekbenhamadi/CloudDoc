package com.clouddoc.contracts.events;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ExpenseEnrichmentRequestedEvent(
        String eventType,
        UUID eventId,
        UUID resultId,
        UUID processingJobId,
        UUID documentId,
        UUID companyId,
        ExpenseSourceData sourceData,
        Instant requestedAt
) {

    public static final String EXPENSE_ENRICHMENT_REQUESTED = "EXPENSE_ENRICHMENT_REQUESTED";

    public record ExpenseSourceData(
            String vendor,
            List<String> lineItemDescriptions
    ) {
    }
}
