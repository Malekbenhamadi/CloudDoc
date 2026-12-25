package com.clouddoc.processing.dto;

import com.clouddoc.processing.entities.ReviewDecision;
import com.clouddoc.processing.entities.TextractResultStatus;
import com.clouddoc.processing.entities.ValidationStatus;
import com.fasterxml.jackson.databind.JsonNode;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record ProcessingResultResponse(
        UUID resultId,
        UUID companyId,
        UUID documentId,
        String textractJobId,
        TextractResultStatus textractResultStatus,
        ValidationStatus validationStatus,
        List<FinancialValidationIssue> validationIssues,
        ReviewDecision reviewDecision,
        JsonNode originalTextractResult,
        JsonNode currentResult,
        Instant createdAt,
        Instant reviewedAt,
        String reviewedBy
) {
}
