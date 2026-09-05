ALTER TABLE accounts
    ADD COLUMN provider_code SMALLINT NULL;

CREATE INDEX IF NOT EXISTS idx_accounts_user_provider
    ON accounts (user_id, provider_code)
    WHERE provider_code IS NOT NULL;

ALTER TABLE transaction_source_metadata
    ADD COLUMN provider_code SMALLINT,
    ADD COLUMN source_document_ref VARCHAR(64),
    ADD COLUMN source_mode SMALLINT;

CREATE UNIQUE INDEX IF NOT EXISTS uq_tsm_source_document_ref
    ON transaction_source_metadata (source_document_ref)
    WHERE source_document_ref IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_tsm_provider_mode
    ON transaction_source_metadata (provider_code, source_mode)
    WHERE provider_code IS NOT NULL;
