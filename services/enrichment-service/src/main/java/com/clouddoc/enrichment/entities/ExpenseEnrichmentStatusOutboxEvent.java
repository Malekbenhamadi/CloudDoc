package com.clouddoc.enrichment.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "expense_enrichment_status_outbox_events", indexes = {
        @Index(name = "idx_enrichment_status_outbox_pending",
                columnList = "published_at, next_attempt_at, created_at")
})
public class ExpenseEnrichmentStatusOutboxEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "processing_job_id", nullable = false, updatable = false)
    private UUID processingJobId;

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

    protected ExpenseEnrichmentStatusOutboxEvent() {
    }

    public ExpenseEnrichmentStatusOutboxEvent(
            UUID id,
            UUID processingJobId,
            String payload,
            Instant createdAt
    ) {
        this.id = id;
        this.processingJobId = processingJobId;
        this.payload = payload;
        this.createdAt = createdAt;
        this.nextAttemptAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getPayload() {
        return payload;
    }

    public Instant getNextAttemptAt() {
        return nextAttemptAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void markPublished(Instant publishedAt) {
        this.publishedAt = publishedAt;
        this.lastError = null;
    }

    public void recordFailure(String error, Instant failedAt) {
        attemptCount++;
        long delaySeconds = Math.min(1L << Math.min(attemptCount, 8), 300);
        nextAttemptAt = failedAt.plusSeconds(delaySeconds);
        lastError = error == null ? "Unknown status event send failure"
                : error.length() > 1000 ? error.substring(0, 1000) : error;
    }
}
