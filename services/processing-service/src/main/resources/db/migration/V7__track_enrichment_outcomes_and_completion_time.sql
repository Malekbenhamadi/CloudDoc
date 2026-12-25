ALTER TABLE processing_jobs
    DROP CONSTRAINT IF EXISTS processing_jobs_processing_status_check;

ALTER TABLE processing_jobs
    ADD CONSTRAINT chk_processing_jobs_processing_status
        CHECK (processing_status IN (
            'QUEUED',
            'PROCESSING',
            'ENRICHING',
            'VALIDATING',
            'COMPLETED',
            'REVIEW_REQUIRED',
            'FAILED',
            'REJECTED'
        ));

ALTER TABLE processing_jobs
    ADD COLUMN enrichment_status VARCHAR(30) NOT NULL DEFAULT 'NOT_STARTED'
        CHECK (enrichment_status IN ('NOT_STARTED', 'PENDING', 'COMPLETED', 'FAILED'));

ALTER TABLE processing_jobs
    ADD COLUMN enrichment_category VARCHAR(40);

ALTER TABLE processing_jobs
    ADD COLUMN completed_at TIMESTAMP WITH TIME ZONE;

UPDATE processing_jobs
SET completed_at = status_changed_at
WHERE processing_status IN ('COMPLETED', 'REVIEW_REQUIRED', 'FAILED', 'REJECTED');
