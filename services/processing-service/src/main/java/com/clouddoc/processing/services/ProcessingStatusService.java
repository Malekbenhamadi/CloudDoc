package com.clouddoc.processing.services;

import com.clouddoc.processing.dto.ProcessingStatusResponse;
import com.clouddoc.processing.entities.ExpenseExtractionResult;
import com.clouddoc.processing.entities.ProcessingJob;
import com.clouddoc.processing.entities.ProcessingJobStatus;
import com.clouddoc.processing.entities.ReviewDecision;
import com.clouddoc.processing.entities.ValidationStatus;
import com.clouddoc.processing.repositories.ExpenseExtractionResultRepository;
import com.clouddoc.processing.repositories.ProcessingJobRepository;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

@Service
public class ProcessingStatusService {

    private final ProcessingJobRepository jobRepository;
    private final ExpenseExtractionResultRepository resultRepository;
    private final ProcessingStatusOutboxService outboxService;
    private final CompanyAccessService companyAccessService;

    public ProcessingStatusService(
            ProcessingJobRepository jobRepository,
            ExpenseExtractionResultRepository resultRepository,
            ProcessingStatusOutboxService outboxService,
            CompanyAccessService companyAccessService
    ) {
        this.jobRepository = jobRepository;
        this.resultRepository = resultRepository;
        this.outboxService = outboxService;
        this.companyAccessService = companyAccessService;
    }

    @Transactional
    public boolean transition(
            ProcessingJob job,
            ProcessingJobStatus nextStatus,
            ValidationStatus validationStatus,
            ReviewDecision reviewDecision
    ) {
        ProcessingJob managedJob = jobRepository.findForUpdateById(job.getId())
                .orElseThrow(() -> new IllegalStateException("Processing job was not found"));
        ProcessingJobStatus previousStatus = managedJob.getStatus();
        Instant now = Instant.now();
        Instant minimumNextChange = managedJob.getStatusChangedAt().plusMillis(1);
        Instant changedAt = now.isAfter(minimumNextChange) ? now : minimumNextChange;
        if (!managedJob.transitionTo(nextStatus, changedAt)) {
            if (validationStatus == null && reviewDecision == null) {
                return false;
            }
            managedJob.touchStatus(changedAt);
        }
        outboxService.recordStatusChange(managedJob, previousStatus, validationStatus, reviewDecision);
        return true;
    }

    @Transactional
    public void recordInitialStatus(ProcessingJob job) {
        outboxService.recordStatusChange(job, null, null, null);
    }

    @Transactional(readOnly = true)
    public ProcessingStatusResponse getStatus(ProcessingJob job) {
        ExpenseExtractionResult result = resultRepository.findByProcessingJobId(job.getId()).orElse(null);
        return new ProcessingStatusResponse(
                job.getId(),
                job.getCompanyId(),
                job.getDocumentId(),
                job.getStatus(),
                job.getEnrichmentStatus(),
                job.getTextractStatus(),
                job.getTextractResultStatus(),
                result == null ? null : result.getValidationStatus(),
                result == null ? null : result.getReviewDecision(),
                job.getLastError(),
                job.getCreatedAt(),
                job.getStatusChangedAt());
    }

    @Transactional(readOnly = true)
    public ProcessingStatusResponse getStatus(java.util.UUID companyId, java.util.UUID documentId, Jwt jwt) {
        companyAccessService.requireCompanyMember(jwt, companyId);
        ProcessingJob job = jobRepository.findByDocumentIdAndCompanyId(documentId, companyId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Processing job not found"));
        return getStatus(job);
    }
}
