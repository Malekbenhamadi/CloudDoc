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
@Table(name = "expense_extraction_results", uniqueConstraints = {
        @UniqueConstraint(name = "uk_expense_extraction_job_id", columnNames = "processing_job_id"),
        @UniqueConstraint(name = "uk_expense_extraction_document_id", columnNames = "document_id"),
        @UniqueConstraint(name = "uk_expense_extraction_textract_job_id", columnNames = "textract_job_id")
})
public class ExpenseExtractionResult {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "processing_job_id", nullable = false, updatable = false)
    private UUID processingJobId;

    @Column(name = "document_id", nullable = false, updatable = false)
    private UUID documentId;

    @Column(name = "company_id", nullable = false, updatable = false)
    private UUID companyId;

    @Column(name = "textract_job_id", nullable = false, updatable = false, length = 64)
    private String textractJobId;

    @Column(name = "model_version", length = 100)
    private String modelVersion;

    @Column(name = "page_count", nullable = false)
    private int pageCount;

    @Column(name = "raw_result_json", nullable = false, columnDefinition = "TEXT", updatable = false)
    private String rawResultJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "textract_result_status", nullable = false, length = 30, updatable = false)
    private TextractResultStatus textractResultStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "validation_status", nullable = false, length = 30)
    private ValidationStatus validationStatus;

    @Column(name = "validation_issues_json", nullable = false, columnDefinition = "TEXT")
    private String validationIssuesJson;

    @Column(name = "corrected_result_json", columnDefinition = "TEXT")
    private String correctedResultJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "review_decision", nullable = false, length = 30)
    private ReviewDecision reviewDecision;

    @Column(name = "reviewed_at")
    private Instant reviewedAt;

    @Column(name = "reviewed_by", length = 255)
    private String reviewedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ExpenseExtractionResult() {
    }

    public ExpenseExtractionResult(
            UUID id,
            UUID processingJobId,
            UUID documentId,
            UUID companyId,
            String textractJobId,
            String modelVersion,
            int pageCount,
            String rawResultJson,
            TextractResultStatus textractResultStatus,
            ValidationStatus validationStatus,
            String validationIssuesJson,
            Instant createdAt
    ) {
        this.id = id;
        this.processingJobId = processingJobId;
        this.documentId = documentId;
        this.companyId = companyId;
        this.textractJobId = textractJobId;
        this.modelVersion = modelVersion;
        this.pageCount = pageCount;
        this.rawResultJson = rawResultJson;
        this.textractResultStatus = textractResultStatus;
        this.validationStatus = validationStatus;
        this.validationIssuesJson = validationIssuesJson;
        this.reviewDecision = ReviewDecision.PENDING;
        this.createdAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public UUID getProcessingJobId() {
        return processingJobId;
    }

    public UUID getDocumentId() {
        return documentId;
    }

    public UUID getCompanyId() {
        return companyId;
    }

    public String getTextractJobId() {
        return textractJobId;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public int getPageCount() {
        return pageCount;
    }

    public String getRawResultJson() {
        return rawResultJson;
    }

    public TextractResultStatus getTextractResultStatus() {
        return textractResultStatus;
    }

    public String getCurrentResultJson() {
        return correctedResultJson == null ? rawResultJson : correctedResultJson;
    }

    public ValidationStatus getValidationStatus() {
        return validationStatus;
    }

    public String getValidationIssuesJson() {
        return validationIssuesJson;
    }

    public ReviewDecision getReviewDecision() {
        return reviewDecision;
    }

    public Instant getReviewedAt() {
        return reviewedAt;
    }

    public String getReviewedBy() {
        return reviewedBy;
    }

    public void applyCorrection(
            String correctedResultJson,
            ValidationStatus validationStatus,
            String validationIssuesJson
    ) {
        this.correctedResultJson = correctedResultJson;
        this.validationStatus = validationStatus;
        this.validationIssuesJson = validationIssuesJson;
    }

    public void recordDecision(ReviewDecision decision, String reviewer, Instant reviewedAt) {
        this.reviewDecision = decision;
        this.reviewedBy = reviewer;
        this.reviewedAt = reviewedAt;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
