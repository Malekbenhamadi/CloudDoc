package com.clouddoc.processing.services;

import com.clouddoc.contracts.events.ExpenseCategory;
import com.clouddoc.contracts.events.ExpenseEnrichmentStatusChangedEvent;
import com.clouddoc.processing.entities.EnrichmentStatus;
import com.clouddoc.processing.entities.ExpenseExtractionResult;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.entities.TextractResultStatus;
import com.clouddoc.processing.entities.ValidationStatus;
import com.clouddoc.processing.repositories.ExpenseEnrichmentOutboxEventRepository;
import com.clouddoc.processing.repositories.ExpenseExtractionResultRepository;
import com.clouddoc.processing.repositories.ProcessingJobRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ExpenseEnrichmentOutcomeService {

    private final ProcessingJobRepository jobRepository;
    private final ExpenseExtractionResultRepository resultRepository;
    private final ExpenseEnrichmentOutboxEventRepository enrichmentOutboxRepository;
    private final ProcessingStatusService processingStatusService;

    public ExpenseEnrichmentOutcomeService(
            ProcessingJobRepository jobRepository,
            ExpenseExtractionResultRepository resultRepository,
            ExpenseEnrichmentOutboxEventRepository enrichmentOutboxRepository,
            ProcessingStatusService processingStatusService
    ) {
        this.jobRepository = jobRepository;
        this.resultRepository = resultRepository;
        this.enrichmentOutboxRepository = enrichmentOutboxRepository;
        this.processingStatusService = processingStatusService;
    }

    @Transactional
    public boolean handle(ExpenseEnrichmentStatusChangedEvent event) {
        validateEvent(event);
        ProcessingJob job = jobRepository.findForUpdateById(event.processingJobId())
                .orElseThrow(() -> new IllegalStateException("Processing job for enrichment event was not found"));
        if (!job.getDocumentId().equals(event.documentId())
                || !job.getCompanyId().equals(event.companyId())) {
            throw new IllegalArgumentException("Expense enrichment event does not match its processing job");
        }
        var request = enrichmentOutboxRepository.findById(event.requestEventId())
                .orElseThrow(() -> new IllegalStateException("Enrichment request for outcome was not found"));
        if (!request.getProcessingJobId().equals(job.getId())) {
            throw new IllegalArgumentException("Expense enrichment outcome does not match its request");
        }
        if (job.getEnrichmentStatus() != EnrichmentStatus.PENDING) {
            return false;
        }
        if (job.getStatus() != ProcessingJobStatus.ENRICHING) {
            throw new IllegalStateException("Processing job is not waiting for enrichment");
        }

        ExpenseExtractionResult result = resultRepository.findByProcessingJobId(job.getId())
                .orElseThrow(() -> new IllegalStateException("Extraction result for enrichment event was not found"));
        if (!result.getId().equals(event.resultId())
                || !result.getDocumentId().equals(event.documentId())
                || !result.getCompanyId().equals(event.companyId())) {
            throw new IllegalArgumentException("Expense enrichment event does not match its extraction result");
        }

        if (ExpenseEnrichmentStatusChangedEvent.COMPLETED.equals(event.status())) {
            ExpenseCategory category;
            try {
                category = ExpenseCategory.valueOf(event.category());
            } catch (IllegalArgumentException | NullPointerException exception) {
                throw new IllegalArgumentException("Expense enrichment event has an unsupported category", exception);
            }
            job.markEnrichmentCompleted(category.name());
        } else {
            job.markEnrichmentFailed();
        }

        ProcessingJobStatus completedStatus = result.getTextractResultStatus() == TextractResultStatus.SUCCEEDED
                && result.getValidationStatus() == ValidationStatus.VALID
                ? ProcessingJobStatus.COMPLETED
                : ProcessingJobStatus.REVIEW_REQUIRED;
        processingStatusService.transition(
                job,
                completedStatus,
                result.getValidationStatus(),
                result.getReviewDecision());
        return true;
    }

    private void validateEvent(ExpenseEnrichmentStatusChangedEvent event) {
        if (event == null
                || !ExpenseEnrichmentStatusChangedEvent.EXPENSE_ENRICHMENT_STATUS_CHANGED.equals(event.eventType())
                || event.eventId() == null
                || event.requestEventId() == null
                || event.resultId() == null
                || event.processingJobId() == null
                || event.documentId() == null
                || event.companyId() == null
                || !(ExpenseEnrichmentStatusChangedEvent.COMPLETED.equals(event.status())
                        || ExpenseEnrichmentStatusChangedEvent.FAILED.equals(event.status()))
                || event.changedAt() == null) {
            throw new IllegalArgumentException("Expense enrichment status event is missing required fields");
        }
        if (ExpenseEnrichmentStatusChangedEvent.COMPLETED.equals(event.status())
                && (event.category() == null || event.category().isBlank())) {
            throw new IllegalArgumentException("Completed enrichment event has no category");
        }
        if (ExpenseEnrichmentStatusChangedEvent.FAILED.equals(event.status()) && event.category() != null) {
            throw new IllegalArgumentException("Failed enrichment event cannot include a category");
        }
    }
}
