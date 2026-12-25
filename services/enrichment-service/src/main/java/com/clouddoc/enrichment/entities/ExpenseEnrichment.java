package com.clouddoc.enrichment.entities;

import com.clouddoc.contracts.events.ExpenseCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "expense_enrichments")
public class ExpenseEnrichment {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "event_id", nullable = false, unique = true, updatable = false)
    private UUID eventId;

    @Column(name = "result_id", nullable = false, unique = true, updatable = false)
    private UUID resultId;

    @Column(name = "document_id", nullable = false, unique = true, updatable = false)
    private UUID documentId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, updatable = false)
    private ExpenseEnrichmentStatus status;

    @Enumerated(EnumType.STRING)
    @Column(length = 40, updatable = false)
    private ExpenseCategory category;

    @Column(name = "normalized_vendor", length = 200, updatable = false)
    private String normalizedVendor;

    @Column(length = 1000, updatable = false)
    private String summary;

    @Column(name = "model_id", nullable = false, length = 255, updatable = false)
    private String modelId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ExpenseEnrichment() {
    }

    public ExpenseEnrichment(
            UUID id,
            UUID eventId,
            UUID resultId,
            UUID documentId,
            UUID companyId,
            ExpenseEnrichmentStatus status,
            ExpenseCategory category,
            String normalizedVendor,
            String summary,
            String modelId,
            Instant createdAt
    ) {
        this.id = id;
        this.eventId = eventId;
        this.resultId = resultId;
        this.documentId = documentId;
        this.companyId = companyId;
        this.status = status;
        this.category = category;
        this.normalizedVendor = normalizedVendor;
        this.summary = summary;
        this.modelId = modelId;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getEventId() {
        return eventId;
    }

    public UUID getResultId() {
        return resultId;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public ExpenseEnrichmentStatus getStatus() {
        return status;
    }

    public ExpenseCategory getCategory() {
        return category;
    }

    public String getNormalizedVendor() {
        return normalizedVendor;
    }

    public String getSummary() {
        return summary;
    }

    public String getModelId() {
        return modelId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
