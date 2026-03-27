CREATE TABLE transaction_import_sessions (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users (id),
    account_id UUID REFERENCES accounts (id),
    parser_version VARCHAR(50) NOT NULL,
    profile VARCHAR(40),
    metadata_json TEXT NOT NULL,
    items_json TEXT NOT NULL,
    warnings_json TEXT NOT NULL,
    stats_json TEXT NOT NULL,
    raw_sha256 VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_transaction_import_sessions_user ON transaction_import_sessions (user_id);
CREATE INDEX idx_transaction_import_sessions_expires ON transaction_import_sessions (expires_at);
