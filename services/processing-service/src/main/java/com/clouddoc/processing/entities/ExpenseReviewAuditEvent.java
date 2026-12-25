package com.clouddoc.processing.entities;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "expense_review_audit_events")
public class ExpenseReviewAuditEvent {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "extraction_result_id", nullable = false, updatable = false)
    private UUID extractionResultId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "actor_subject", nullable = false, updatable = false, length = 255)
    private String actorSubject;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false, length = 30)
    private ReviewAuditAction action;

    @Column(nullable = false, updatable = false, length = 1000)
    private String reason;

    @Column(name = "previous_result_json", columnDefinition = "TEXT", updatable = false)
    private String previousResultJson;

    @Column(name = "new_result_json", columnDefinition = "TEXT", updatable = false)
    private String newResultJson;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ExpenseReviewAuditEvent() {
    }

    public ExpenseReviewAuditEvent(
            UUID id,
            UUID extractionResultId,
            UUID companyId,
            UUID documentId,
            String actorSubject,
            ReviewAuditAction action,
            String reason,
            String previousResultJson,
            String newResultJson,
            Instant createdAt
    ) {
        this.id = id;
        this.extractionResultId = extractionResultId;
        this.companyId = companyId;
        this.documentId = documentId;
        this.actorSubject = actorSubject;
        this.action = action;
        this.reason = reason;
        this.previousResultJson = previousResultJson;
        this.newResultJson = newResultJson;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getExtractionResultId() {
        return extractionResultId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public String getActorSubject() {
        return actorSubject;
    }

    public ReviewAuditAction getAction() {
        return action;
    }

    public String getReason() {
        return reason;
    }

    public String getPreviousResultJson() {
        return previousResultJson;
    }

    public String getNewResultJson() {
        return newResultJson;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
