CREATE TABLE expense_enrichment_status_outbox_events (
    id UUID PRIMARY KEY,
    processing_job_id UUID NOT NULL,
    payload TEXT NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0 CHECK (attempt_count >= 0),
    next_attempt_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_error VARCHAR(1000),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    published_at TIMESTAMP WITH TIME ZONE
);

CREATE INDEX idx_enrichment_status_outbox_pending
    ON expense_enrichment_status_outbox_events (published_at, next_attempt_at, created_at);
