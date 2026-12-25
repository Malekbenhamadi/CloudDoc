ALTER TABLE processing_jobs
    ADD COLUMN textract_result_status VARCHAR(30) NOT NULL DEFAULT 'PENDING'
        CHECK (textract_result_status IN ('PENDING', 'SUCCEEDED', 'PARTIAL_SUCCESS', 'FAILED'));

CREATE TABLE expense_extraction_results (
    id UUID PRIMARY KEY,
    processing_job_id UUID NOT NULL UNIQUE REFERENCES processing_jobs(id),
    document_id UUID NOT NULL UNIQUE,
    company_id UUID NOT NULL,
    textract_job_id VARCHAR(64) NOT NULL UNIQUE,
    model_version VARCHAR(100),
    page_count INTEGER NOT NULL CHECK (page_count >= 0),
    raw_result_json TEXT NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
