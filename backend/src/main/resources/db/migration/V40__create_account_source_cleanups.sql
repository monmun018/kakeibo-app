CREATE TABLE account_source_cleanups (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    account_id UUID NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at TIMESTAMPTZ
);

CREATE INDEX idx_account_source_cleanups_pending
    ON account_source_cleanups(created_at)
    WHERE status = 'PENDING';

CREATE INDEX idx_account_source_cleanups_user
    ON account_source_cleanups(user_id);
