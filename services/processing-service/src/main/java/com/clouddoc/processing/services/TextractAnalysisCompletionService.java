package com.clouddoc.processing.services;

import com.clouddoc.processing.dto.TextractAnalysisSnapshot;
import com.clouddoc.processing.entities.ExpenseExtractionResult;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.TextractResultStatus;
import com.clouddoc.processing.repositories.ExpenseExtractionResultRepository;
import com.clouddoc.processing.repositories.ProcessingJobRepository;
import com.clouddoc.processing.dto.FinancialValidationReport;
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
    private final ObjectMapper objectMapper;

    public TextractAnalysisCompletionService(
            ProcessingJobRepository processingJobRepository,
            ExpenseExtractionResultRepository extractionResultRepository,
            DeterministicInvoiceValidator validator,
            ObjectMapper objectMapper
    ) {
        this.processingJobRepository = processingJobRepository;
        this.extractionResultRepository = extractionResultRepository;
        this.validator = validator;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public Optional<ProcessingJob> findJob(String textractJobId) {
        return processingJobRepository.findByTextractJobId(textractJobId);
    }

    @Transactional
    public void markFailed(String textractJobId, String statusMessage) {
        ProcessingJob job = processingJobRepository.findByTextractJobId(textractJobId)
                .orElseThrow(() -> new IllegalStateException("No processing job exists for Textract job"));
        if (job.getTextractResultStatus() != TextractResultStatus.PENDING) {
            return;
        }
        job.markTextractFailure(statusMessage);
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
        ProcessingJob job = processingJobRepository.findByTextractJobId(textractJobId)
                .orElseThrow(() -> new IllegalStateException("No processing job exists for Textract job"));
        if (job.getTextractResultStatus() != TextractResultStatus.PENDING
                || extractionResultRepository.existsByProcessingJobId(job.getId())) {
            return;
        }

        try {
            FinancialValidationReport validationReport = validator.validate(
                    snapshot,
                    job.getCompanyId(),
                    job.getDocumentId());
            extractionResultRepository.save(new ExpenseExtractionResult(
                    UUID.randomUUID(),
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
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Could not serialize Textract analysis results", exception);
        }
        job.markTextractResult(resultStatus);
    }
}
