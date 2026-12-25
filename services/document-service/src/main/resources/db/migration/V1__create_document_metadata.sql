CREATE TABLE documents (
    id UUID PRIMARY KEY,
    company_id UUID NOT NULL,
    s3_key VARCHAR(512) NOT NULL UNIQUE,
    original_filename VARCHAR(255) NOT NULL,
    mime_type VARCHAR(100) NOT NULL,
    file_size BIGINT NOT NULL CHECK (file_size > 0),
    document_type VARCHAR(20) NOT NULL CHECK (document_type IN ('INVOICE', 'RECEIPT')),
    status VARCHAR(30) NOT NULL CHECK (status IN ('REGISTERED', 'UPLOADED')),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_documents_company_created_at ON documents (company_id, created_at);
