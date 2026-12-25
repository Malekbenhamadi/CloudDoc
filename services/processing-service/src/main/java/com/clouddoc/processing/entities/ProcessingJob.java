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

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ProcessingJobStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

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
        this.createdAt = createdAt;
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

    public ProcessingJobStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
