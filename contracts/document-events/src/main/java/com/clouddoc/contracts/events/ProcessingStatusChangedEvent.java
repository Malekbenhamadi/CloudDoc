package com.clouddoc.contracts.events;

import java.time.Instant;
import java.util.UUID;

public record ProcessingStatusChangedEvent(
        String eventType,
        UUID eventId,
        UUID processingJobId,
        UUID documentId,
        UUID companyId,
        String previousStatus,
        String status,
        String validationStatus,
        String reviewDecision,
        String enrichmentStatus,
        Instant changedAt
) {

    public static final String PROCESSING_STATUS_CHANGED = "PROCESSING_STATUS_CHANGED";
}
