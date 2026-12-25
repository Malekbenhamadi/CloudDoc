ALTER TABLE processing_jobs
    ADD COLUMN textract_job_id VARCHAR(64) UNIQUE;

ALTER TABLE processing_jobs
    ADD COLUMN textract_status VARCHAR(30) NOT NULL DEFAULT 'NOT_STARTED'
        CHECK (textract_status IN ('NOT_STARTED', 'SUBMITTED'));

ALTER TABLE processing_jobs
    ADD COLUMN start_attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (start_attempt_count >= 0);

ALTER TABLE processing_jobs
    ADD COLUMN next_attempt_at TIMESTAMP WITH TIME ZONE;

ALTER TABLE processing_jobs
    ADD COLUMN last_error VARCHAR(1000);

ALTER TABLE processing_jobs
    ADD COLUMN textract_submitted_at TIMESTAMP WITH TIME ZONE;

UPDATE processing_jobs
SET next_attempt_at = created_at
WHERE next_attempt_at IS NULL;

ALTER TABLE processing_jobs
    ALTER COLUMN next_attempt_at SET NOT NULL;
