ALTER TABLE expense_extraction_results
    ADD COLUMN textract_result_status VARCHAR(30) NOT NULL DEFAULT 'SUCCEEDED'
        CHECK (textract_result_status IN ('SUCCEEDED', 'PARTIAL_SUCCESS'));

ALTER TABLE expense_extraction_results
    ADD COLUMN validation_status VARCHAR(30) NOT NULL DEFAULT 'REVIEW_REQUIRED'
        CHECK (validation_status IN ('VALID', 'REVIEW_REQUIRED', 'INVALID'));

ALTER TABLE expense_extraction_results
    ADD COLUMN validation_issues_json TEXT NOT NULL DEFAULT '[]';

ALTER TABLE expense_extraction_results
    ADD COLUMN corrected_result_json TEXT;

ALTER TABLE expense_extraction_results
    ADD COLUMN review_decision VARCHAR(30) NOT NULL DEFAULT 'PENDING'
        CHECK (review_decision IN ('PENDING', 'APPROVED', 'REJECTED'));

ALTER TABLE expense_extraction_results
    ADD COLUMN reviewed_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE expense_extraction_results
    ADD COLUMN reviewed_by VARCHAR(255);

CREATE TABLE expense_review_audit_events (
    id UUID PRIMARY KEY,
    extraction_result_id UUID NOT NULL REFERENCES expense_extraction_results(id),
    company_id UUID NOT NULL,
    document_id UUID NOT NULL,
    actor_subject VARCHAR(255) NOT NULL,
    action VARCHAR(30) NOT NULL CHECK (action IN ('CORRECTION', 'APPROVED', 'REJECTED')),
    reason VARCHAR(1000) NOT NULL,
    previous_result_json TEXT,
    new_result_json TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_review_audit_result_created
    ON expense_review_audit_events (extraction_result_id, created_at);

CREATE INDEX idx_extraction_results_company_document
    ON expense_extraction_results (company_id, document_id);
