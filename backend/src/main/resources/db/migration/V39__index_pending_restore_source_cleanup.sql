ALTER TABLE restore_sessions
    ADD COLUMN cleanup_source_documents JSONB NOT NULL DEFAULT '{}'::jsonb;

CREATE UNIQUE INDEX idx_restore_sessions_one_pending_cleanup_per_user
    ON restore_sessions(user_id)
    WHERE status = 'CLEANUP_PENDING';
