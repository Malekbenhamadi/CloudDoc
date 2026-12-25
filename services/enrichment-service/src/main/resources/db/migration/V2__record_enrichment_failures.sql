ALTER TABLE expense_enrichments
    ADD COLUMN status VARCHAR(30) NOT NULL DEFAULT 'COMPLETED'
        CHECK (status IN ('COMPLETED', 'FAILED'));

ALTER TABLE expense_enrichments
    ALTER COLUMN category DROP NOT NULL;

ALTER TABLE expense_enrichments
    ALTER COLUMN normalized_vendor DROP NOT NULL;

ALTER TABLE expense_enrichments
    ALTER COLUMN summary DROP NOT NULL;
