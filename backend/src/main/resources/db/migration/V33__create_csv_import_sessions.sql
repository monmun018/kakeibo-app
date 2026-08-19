CREATE TABLE csv_import_sessions (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    original_filename VARCHAR(255) NOT NULL,
    file_sha256 VARCHAR(128) NOT NULL,
    detected_encoding VARCHAR(32) NOT NULL,
    detected_delimiter CHAR(1) NOT NULL,
    column_mapping_json JSONB NOT NULL DEFAULT '{}',
    preview_rows_json JSONB NOT NULL DEFAULT '[]',
    raw_payload_path VARCHAR(500),
    total_rows INT NOT NULL DEFAULT 0,
    valid_rows INT,
    error_rows INT,
    unmatched_strategy VARCHAR(16) NOT NULL DEFAULT 'STRICT',
    status VARCHAR(32) NOT NULL DEFAULT 'PREVIEWING',
    committed_count INT,
    skipped_count INT,
    error_report_path VARCHAR(500),
    target_account_id UUID REFERENCES accounts(id),
    target_category_id UUID REFERENCES categories(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_csv_import_sessions_user ON csv_import_sessions(user_id, created_at DESC);
CREATE INDEX idx_csv_import_sessions_cleanup ON csv_import_sessions(expires_at)
    WHERE status IN ('COMMITTED', 'EXPIRED');
