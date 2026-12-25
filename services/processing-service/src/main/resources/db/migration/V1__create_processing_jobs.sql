CREATE TABLE processing_jobs (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL UNIQUE,
    document_id UUID NOT NULL UNIQUE,
    company_id UUID NOT NULL,
    s3_key VARCHAR(512) NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN ('QUEUED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);
