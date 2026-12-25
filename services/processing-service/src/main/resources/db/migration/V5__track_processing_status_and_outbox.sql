ALTER TABLE processing_jobs
    ADD COLUMN processing_status VARCHAR(30) NOT NULL DEFAULT 'QUEUED'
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
    ADD COLUMN status_changed_at TIMESTAMP WITH TIME ZONE;

UPDATE processing_jobs
SET status_changed_at = created_at
WHERE status_changed_at IS NULL;

ALTER TABLE processing_jobs
    ALTER COLUMN status_changed_at SET NOT NULL;

ALTER TABLE processing_jobs
    DROP COLUMN status;

CREATE TABLE processing_status_outbox_events (
    id UUID PRIMARY KEY,
    processing_job_id UUID NOT NULL REFERENCES processing_jobs(id),
    event_type VARCHAR(50) NOT NULL,
    payload TEXT NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_error VARCHAR(1000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_processing_status_outbox_pending
    ON processing_status_outbox_events (published_at, next_attempt_at, created_at);
