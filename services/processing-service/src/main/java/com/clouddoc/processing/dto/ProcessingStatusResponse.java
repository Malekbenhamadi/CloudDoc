package com.clouddoc.processing.dto;

import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.entities.EnrichmentStatus;
import com.clouddoc.processing.entities.ReviewDecision;
import com.clouddoc.processing.entities.TextractResultStatus;
import com.clouddoc.processing.entities.TextractSubmissionStatus;
import com.clouddoc.processing.entities.ValidationStatus;

import java.time.Instant;
import java.util.UUID;

public record ProcessingStatusResponse(
        UUID processingJobId,
        UUID companyId,
        UUID documentId,
        ProcessingJobStatus status,
        EnrichmentStatus enrichmentStatus,
        TextractSubmissionStatus textractSubmissionStatus,
        TextractResultStatus textractResultStatus,
        ValidationStatus validationStatus,
        ReviewDecision reviewDecision,
        String lastError,
        Instant createdAt,
        Instant statusChangedAt
) {
}
