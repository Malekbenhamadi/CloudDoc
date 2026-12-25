CREATE TABLE expense_enrichments (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL UNIQUE,
    result_id UUID NOT NULL UNIQUE,
    document_id UUID NOT NULL UNIQUE,
    company_id UUID NOT NULL,
    category VARCHAR(40) NOT NULL
        CHECK (category IN (
            'TRAVEL', 'MEALS', 'OFFICE_SUPPLIES', 'SOFTWARE', 'UTILITIES',
            'PROFESSIONAL_SERVICES', 'SHIPPING', 'RENT', 'INSURANCE', 'TAXES',
            'EQUIPMENT', 'MARKETING', 'OTHER'
        )),
    normalized_vendor VARCHAR(200) NOT NULL,
    summary VARCHAR(1000) NOT NULL,
    model_id VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_expense_enrichments_company_document
    ON expense_enrichments (company_id, document_id);
