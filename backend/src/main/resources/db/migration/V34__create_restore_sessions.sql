CREATE TABLE restore_sessions (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    strategy VARCHAR(32),
    status VARCHAR(32) NOT NULL DEFAULT 'UPLOADED',
    manifest_json JSONB NOT NULL,
    preview_json JSONB,
    file_path VARCHAR(500),
    error_message VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_restore_sessions_user ON restore_sessions(user_id, created_at DESC);
CREATE INDEX idx_restore_sessions_cleanup ON restore_sessions(expires_at)
    WHERE status IN ('COMMITTED', 'FAILED', 'EXPIRED');
