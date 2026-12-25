package com.clouddoc.processing.services;

import com.clouddoc.processing.dto.TextractAnalysisSnapshot;
import com.clouddoc.processing.dto.FinancialValidationReport;
import com.clouddoc.processing.entities.ExpenseExtractionResult;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.entities.ReviewDecision;
import com.clouddoc.processing.entities.TextractResultStatus;
import com.clouddoc.processing.entities.ValidationStatus;
import com.clouddoc.processing.repositories.ExpenseExtractionResultRepository;
import com.clouddoc.processing.repositories.ProcessingJobRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class TextractAnalysisCompletionService {

    private final ProcessingJobRepository processingJobRepository;
    private final ExpenseExtractionResultRepository extractionResultRepository;
    private final DeterministicInvoiceValidator validator;
    private final ProcessingStatusService processingStatusService;
    private final ExpenseEnrichmentOutboxService enrichmentOutboxService;
    private final ObjectMapper objectMapper;

    public TextractAnalysisCompletionService(
            ProcessingJobRepository processingJobRepository,
            ExpenseExtractionResultRepository extractionResultRepository,
            DeterministicInvoiceValidator validator,
            ProcessingStatusService processingStatusService,
            ExpenseEnrichmentOutboxService enrichmentOutboxService,
            ObjectMapper objectMapper
    ) {
        this.processingJobRepository = processingJobRepository;
        this.extractionResultRepository = extractionResultRepository;
        this.validator = validator;
        this.processingStatusService = processingStatusService;
        this.enrichmentOutboxService = enrichmentOutboxService;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public Optional<ProcessingJob> findJob(String textractJobId) {
        return processingJobRepository.findByTextractJobId(textractJobId);
    }

    @Transactional
    public void markFailed(String textractJobId, String statusMessage) {
        ProcessingJob job = processingJobRepository.findForUpdateByTextractJobId(textractJobId)
                .orElseThrow(() -> new IllegalStateException("No processing job exists for Textract job"));
        if (job.getTextractResultStatus() != TextractResultStatus.PENDING) {
            return;
        }
        job.markTextractFailure(statusMessage);
        processingStatusService.transition(job, ProcessingJobStatus.FAILED, null, null);
    }

    @Transactional
    public boolean markValidating(String textractJobId) {
        ProcessingJob job = processingJobRepository.findForUpdateByTextractJobId(textractJobId)
                .orElseThrow(() -> new IllegalStateException("No processing job exists for Textract job"));
        if (job.getTextractResultStatus() != TextractResultStatus.PENDING) {
            return false;
        }
        if (job.getStatus() == ProcessingJobStatus.PROCESSING) {
            processingStatusService.transition(job, ProcessingJobStatus.VALIDATING, null, null);
            return true;
        }
        return job.getStatus() == ProcessingJobStatus.VALIDATING;
    }

    @Transactional
    public void persistResults(
            String textractJobId,
            TextractResultStatus resultStatus,
            TextractAnalysisSnapshot snapshot
    ) {
        if (resultStatus != TextractResultStatus.SUCCEEDED
                && resultStatus != TextractResultStatus.PARTIAL_SUCCESS) {
            throw new IllegalArgumentException("Only successful Textract results can be persisted");
        }
        ProcessingJob job = processingJobRepository.findForUpdateByTextractJobId(textractJobId)
                .orElseThrow(() -> new IllegalStateException("No processing job exists for Textract job"));
        if (job.getTextractResultStatus() != TextractResultStatus.PENDING
                || extractionResultRepository.existsByProcessingJobId(job.getId())) {
            return;
        }
        if (job.getStatus() != ProcessingJobStatus.VALIDATING) {
            throw new IllegalStateException("Textract results cannot be persisted before validation begins");
        }

        try {
            FinancialValidationReport validationReport = validator.validate(
                    snapshot,
                    job.getCompanyId(),
                    job.getDocumentId());
            UUID resultId = UUID.randomUUID();
            extractionResultRepository.save(new ExpenseExtractionResult(
                    resultId,
                    job.getId(),
                    job.getDocumentId(),
                    job.getCompanyId(),
                    textractJobId,
                    snapshot.modelVersion(),
                    snapshot.pageCount(),
                    objectMapper.writeValueAsString(snapshot),
                    resultStatus,
                    validationReport.status(),
                    objectMapper.writeValueAsString(validationReport.issues()),
                    Instant.now()));
            enrichmentOutboxService.requestEnrichment(job, resultId, snapshot);
            ProcessingJobStatus finalStatus = resultStatus == TextractResultStatus.SUCCEEDED
                    && validationReport.status() == ValidationStatus.VALID
                    ? ProcessingJobStatus.COMPLETED
                    : ProcessingJobStatus.REVIEW_REQUIRED;
            job.markTextractResult(resultStatus);
            processingStatusService.transition(
                    job,
                    finalStatus,
                    validationReport.status(),
                    ReviewDecision.PENDING);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize Textract analysis results", exception);
        }
    }
}
