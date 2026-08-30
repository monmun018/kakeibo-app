CREATE TABLE notifications (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    source_event_id UUID NOT NULL,
    notification_type VARCHAR(64) NOT NULL,
    category VARCHAR(32) NOT NULL,
    priority VARCHAR(16) NOT NULL,
    content_params JSONB NOT NULL DEFAULT '{}'::jsonb,
    action_type VARCHAR(48),
    action_params JSONB NOT NULL DEFAULT '{}'::jsonb,
    deduplication_key VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    read_at TIMESTAMPTZ,
    dismissed_at TIMESTAMPTZ,
    CONSTRAINT uq_notifications_user_dedup UNIQUE (user_id, deduplication_key)
);

CREATE INDEX idx_notifications_user_visible_created
    ON notifications (user_id, dismissed_at, created_at DESC, id DESC);
CREATE INDEX idx_notifications_user_unread
    ON notifications (user_id, created_at DESC)
    WHERE read_at IS NULL AND dismissed_at IS NULL;
