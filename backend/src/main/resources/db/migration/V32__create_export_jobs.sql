CREATE TABLE export_jobs (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    export_type VARCHAR(32) NOT NULL,
    format VARCHAR(16) NOT NULL,
    scope VARCHAR(16),
    filters_json JSONB,
    status VARCHAR(32) NOT NULL DEFAULT 'QUEUED',
    file_path VARCHAR(500),
    file_size_bytes BIGINT,
    row_count INT,
    error_message VARCHAR(500),
    started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_export_jobs_user ON export_jobs(user_id, created_at DESC);
CREATE INDEX idx_export_jobs_queue ON export_jobs(status, created_at)
    WHERE status IN ('QUEUED', 'PROCESSING');
CREATE INDEX idx_export_jobs_cleanup ON export_jobs(expires_at)
    WHERE status IN ('COMPLETED', 'FAILED');
