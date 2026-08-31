CREATE TABLE IF NOT EXISTS bank_import_rules (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id),
    provider_code SMALLINT NOT NULL,
    source_account_id UUID NULL REFERENCES accounts(id) ON DELETE CASCADE,
    name VARCHAR(100) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    priority INTEGER NOT NULL DEFAULT 0,
    condition_json JSONB NOT NULL,
    action_kind SMALLINT NOT NULL,
    suggested_category_id UUID NULL REFERENCES categories(id) ON DELETE SET NULL,
    suggested_target_account_id UUID NULL REFERENCES accounts(id) ON DELETE SET NULL,
    suggested_target_provider_code SMALLINT NULL,
    application_mode SMALLINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_bank_import_rules_user_provider
    ON bank_import_rules (user_id, provider_code, priority DESC);
