package com.clouddoc.processing.dto;

import com.clouddoc.processing.entities.ReviewAuditAction;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.UUID;

public record ReviewAuditResponse(
        UUID id,
        String actorSubject,
        ReviewAuditAction action,
        String reason,
        JsonNode previousResult,
        JsonNode newResult,
        Instant createdAt
) {
}
