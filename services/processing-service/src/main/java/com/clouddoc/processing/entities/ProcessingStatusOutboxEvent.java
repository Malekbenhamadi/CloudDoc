package com.clouddoc.processing.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "processing_status_outbox_events", indexes = {
        @Index(
                name = "idx_processing_status_outbox_pending",
                columnList = "published_at, next_attempt_at, created_at")
})
public class ProcessingStatusOutboxEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "processing_job_id", nullable = false, updatable = false)
    private UUID processingJobId;

    @Column(name = "event_type", nullable = false, updatable = false, length = 50)
    private String eventType;

    @Column(nullable = false, columnDefinition = "TEXT", updatable = false)
    private String payload;

    @Column(name = "attempt_count", nullable = false)
    private int attemptCount;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "last_error", length = 1000)
    private String lastError;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    protected ProcessingStatusOutboxEvent() {
    }

    public ProcessingStatusOutboxEvent(
            UUID id,
            UUID processingJobId,
            String eventType,
            String payload,
            Instant createdAt
    ) {
        this.id = id;
        this.processingJobId = processingJobId;
        this.eventType = eventType;
        this.payload = payload;
        this.nextAttemptAt = createdAt;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProcessingJobId() {
        return processingJobId;
    }

    public String getEventType() {
        return eventType;
    }

    public String getPayload() {
        return payload;
    }

    public int getAttemptCount() {
        return attemptCount;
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

    public Instant getPublishedAt() {
        return publishedAt;
    }

    public void markPublished(Instant publishedAt) {
        this.publishedAt = publishedAt;
        this.lastError = null;
    }

    public void recordFailure(String error, Instant failedAt) {
        attemptCount++;
        long retryDelaySeconds = Math.min(1L << Math.min(attemptCount, 8), 300);
        nextAttemptAt = failedAt.plusSeconds(retryDelaySeconds);
        lastError = error.length() > 1000 ? error.substring(0, 1000) : error;
    }
}
