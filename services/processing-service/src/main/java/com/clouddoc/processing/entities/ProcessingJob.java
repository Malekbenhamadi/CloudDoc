package com.clouddoc.processing.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "processing_jobs", uniqueConstraints = {
        @UniqueConstraint(name = "uk_processing_jobs_event_id", columnNames = "event_id"),
        @UniqueConstraint(name = "uk_processing_jobs_document_id", columnNames = "document_id")
})
public class ProcessingJob {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "event_id", nullable = false, updatable = false)
    private UUID eventId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(name = "s3_key", nullable = false, updatable = false, length = 512)
    private String s3Key;

    @Column(name = "textract_job_id", unique = true, length = 64)
    private String textractJobId;

    @Enumerated(EnumType.STRING)
    @Column(name = "processing_status", nullable = false, length = 30)
    private ProcessingJobStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "textract_status", nullable = false, length = 30)
    private TextractSubmissionStatus textractStatus;

    @Column(name = "start_attempt_count", nullable = false)
    private int startAttemptCount;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "status_changed_at", nullable = false)
    private Instant statusChangedAt;

    @Column(name = "textract_submitted_at")
    private Instant textractSubmittedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "textract_result_status", nullable = false, length = 30)
    private TextractResultStatus textractResultStatus;

    protected ProcessingJob() {
    }

    public ProcessingJob(
            UUID id,
            UUID eventId,
            UUID documentId,
            UUID companyId,
            String s3Key,
            ProcessingJobStatus status,
            Instant createdAt
    ) {
        this.id = id;
        this.eventId = eventId;
        this.documentId = documentId;
        this.companyId = companyId;
        this.s3Key = s3Key;
        this.status = status;
        this.textractStatus = TextractSubmissionStatus.NOT_STARTED;
        this.textractResultStatus = TextractResultStatus.PENDING;
        this.createdAt = createdAt;
        this.statusChangedAt = createdAt;
        this.nextAttemptAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public String getS3Key() {
        return s3Key;
    }

    public String getTextractJobId() {
        return textractJobId;
    }

    public ProcessingJobStatus getStatus() {
        return status;
    }

    public TextractSubmissionStatus getTextractStatus() {
        return textractStatus;
    }

    public int getStartAttemptCount() {
        return startAttemptCount;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public String getLastError() {
        return lastError;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getStatusChangedAt() {
        return statusChangedAt;
    }

    public Instant getTextractSubmittedAt() {
        return textractSubmittedAt;
    }

    public TextractResultStatus getTextractResultStatus() {
        return textractResultStatus;
    }

    public void markTextractSubmitted(String textractJobId, Instant submittedAt) {
        this.textractJobId = textractJobId;
        this.textractStatus = TextractSubmissionStatus.SUBMITTED;
        this.textractSubmittedAt = submittedAt;
        this.lastError = null;
    }

    public void recordTextractStartFailure(String error, Instant failedAt) {
        startAttemptCount++;
        long retryDelaySeconds = Math.min(1L << Math.min(startAttemptCount, 8), 300);
        nextAttemptAt = failedAt.plusSeconds(retryDelaySeconds);
        lastError = error.length() > 1000 ? error.substring(0, 1000) : error;
    }

    public void markTextractResult(TextractResultStatus resultStatus) {
        this.textractResultStatus = resultStatus;
        this.lastError = null;
    }

    public boolean transitionTo(ProcessingJobStatus nextStatus, Instant changedAt) {
        if (status == nextStatus) {
            return false;
        }
        boolean allowed = switch (status) {
            case QUEUED -> nextStatus == ProcessingJobStatus.PROCESSING;
            case PROCESSING -> nextStatus == ProcessingJobStatus.VALIDATING
                    || nextStatus == ProcessingJobStatus.FAILED;
            case VALIDATING -> nextStatus == ProcessingJobStatus.COMPLETED
                    || nextStatus == ProcessingJobStatus.REVIEW_REQUIRED
                    || nextStatus == ProcessingJobStatus.FAILED;
            case COMPLETED -> nextStatus == ProcessingJobStatus.REVIEW_REQUIRED
                    || nextStatus == ProcessingJobStatus.REJECTED;
            case REVIEW_REQUIRED -> nextStatus == ProcessingJobStatus.COMPLETED
                    || nextStatus == ProcessingJobStatus.REJECTED;
            case FAILED, REJECTED -> false;
        };
        if (!allowed) {
            throw new IllegalStateException("Unsupported processing status transition: " + status + " -> " + nextStatus);
        }
        status = nextStatus;
        statusChangedAt = changedAt;
        return true;
    }

    public void touchStatus(Instant changedAt) {
        statusChangedAt = changedAt;
    }

    public void markTextractFailure(String error) {
        this.textractResultStatus = TextractResultStatus.FAILED;
        this.lastError = error == null
                ? "Textract reported a failed analysis"
                : error.length() > 1000 ? error.substring(0, 1000) : error;
    }
}
