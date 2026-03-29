CREATE TABLE receipt_draft_corrections (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    draft_id UUID NOT NULL REFERENCES receipt_drafts (id),
    receipt_id UUID NOT NULL REFERENCES receipt_sessions (id),
    user_id UUID NOT NULL REFERENCES users (id),
    source_version BIGINT NOT NULL,
    target_version BIGINT NOT NULL,
    status VARCHAR(20) NOT NULL,
    corrections_json JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    confirmed_at TIMESTAMPTZ,
    CONSTRAINT chk_receipt_draft_corrections_status CHECK (status IN ('RECORDED', 'CONFIRMED'))
);

CREATE INDEX idx_receipt_draft_corrections_draft_created
    ON receipt_draft_corrections (draft_id, created_at DESC);

CREATE INDEX idx_receipt_draft_corrections_status
    ON receipt_draft_corrections (status, created_at DESC);
