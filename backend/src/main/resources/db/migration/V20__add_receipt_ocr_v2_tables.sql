CREATE TABLE receipt_sessions (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users (id),
    receipt_status VARCHAR(40) NOT NULL,
    processing_stage VARCHAR(80),
    original_file_name VARCHAR(200) NOT NULL,
    original_content_type VARCHAR(100) NOT NULL,
    original_size_bytes BIGINT NOT NULL,
    object_key VARCHAR(500),
    preview_object_key VARCHAR(500),
    merchant_preview VARCHAR(160),
    total_preview NUMERIC(18, 2),
    currency_preview VARCHAR(10),
    error_code VARCHAR(120),
    error_message TEXT,
    retryable BOOLEAN NOT NULL DEFAULT FALSE,
    registration_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    uploaded_at TIMESTAMPTZ,
    processing_started_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    confirmed_at TIMESTAMPTZ,
    confirmed_transaction_id UUID REFERENCES transactions (id),
    awaiting_upload_expires_at TIMESTAMPTZ,
    last_stage_updated_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_receipt_sessions_status
        CHECK (receipt_status IN ('AWAITING_UPLOAD', 'PROCESSING', 'READY_FOR_REVIEW', 'CONFIRMED', 'FAILED')),
    CONSTRAINT chk_receipt_sessions_stage
        CHECK (
            processing_stage IS NULL OR
            processing_stage IN ('FILE_ACCEPTED', 'QUEUED', 'NORMALIZING', 'OCR_RUNNING', 'OCR_DONE', 'AI_PARSING', 'AI_DONE', 'DRAFT_SAVING', 'DRAFT_READY', 'ERROR')
        )
);

CREATE TABLE receipt_processing_jobs (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    receipt_id UUID NOT NULL REFERENCES receipt_sessions (id),
    job_status VARCHAR(40) NOT NULL,
    stage VARCHAR(80) NOT NULL,
    attempt_no INTEGER NOT NULL,
    stage_attempt INTEGER NOT NULL DEFAULT 1,
    queue_message_id VARCHAR(200),
    error_code VARCHAR(120),
    error_message TEXT,
    retryable BOOLEAN NOT NULL DEFAULT FALSE,
    queued_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    last_heartbeat_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_receipt_processing_jobs_status
        CHECK (job_status IN ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED')),
    CONSTRAINT chk_receipt_processing_jobs_stage
        CHECK (stage IN ('FILE_ACCEPTED', 'QUEUED', 'NORMALIZING', 'OCR_RUNNING', 'OCR_DONE', 'AI_PARSING', 'AI_DONE', 'DRAFT_SAVING', 'DRAFT_READY', 'ERROR'))
);

CREATE TABLE receipt_drafts (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    receipt_id UUID NOT NULL REFERENCES receipt_sessions (id),
    merchant_name VARCHAR(160),
    purchased_at DATE,
    currency VARCHAR(10),
    subtotal NUMERIC(18, 2),
    tax NUMERIC(18, 2),
    total NUMERIC(18, 2),
    category_id UUID REFERENCES categories (id),
    warnings_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    items_json JSONB NOT NULL DEFAULT '[]'::jsonb,
    confidence_score NUMERIC(5, 4),
    raw_ocr_text_ref VARCHAR(500),
    raw_ai_output_ref VARCHAR(500),
    draft_status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    version BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_receipt_drafts_receipt UNIQUE (receipt_id),
    CONSTRAINT chk_receipt_drafts_status CHECK (draft_status IN ('ACTIVE', 'CONFIRMED')),
    CONSTRAINT chk_receipt_drafts_version CHECK (version >= 0)
);

CREATE TABLE receipt_confirm_requests (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    draft_id UUID NOT NULL REFERENCES receipt_drafts (id),
    receipt_id UUID NOT NULL REFERENCES receipt_sessions (id),
    user_id UUID NOT NULL REFERENCES users (id),
    idempotency_key VARCHAR(120) NOT NULL,
    request_hash VARCHAR(120) NOT NULL,
    status VARCHAR(20) NOT NULL,
    transaction_id UUID REFERENCES transactions (id),
    response_json JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_receipt_confirm_requests_user_key UNIQUE (user_id, idempotency_key),
    CONSTRAINT chk_receipt_confirm_requests_status CHECK (status IN ('STARTED', 'SUCCEEDED', 'FAILED'))
);

CREATE INDEX idx_receipt_sessions_user_created
    ON receipt_sessions (user_id, created_at DESC);

CREATE INDEX idx_receipt_sessions_user_status_updated
    ON receipt_sessions (user_id, receipt_status, updated_at DESC);

CREATE INDEX idx_receipt_sessions_status_expiry
    ON receipt_sessions (receipt_status, awaiting_upload_expires_at);

CREATE INDEX idx_receipt_sessions_confirmed_transaction
    ON receipt_sessions (confirmed_transaction_id);

CREATE INDEX idx_receipt_processing_jobs_receipt_created
    ON receipt_processing_jobs (receipt_id, created_at DESC);

CREATE UNIQUE INDEX ux_receipt_processing_jobs_receipt_attempt
    ON receipt_processing_jobs (receipt_id, attempt_no);

CREATE UNIQUE INDEX ux_receipt_processing_jobs_active
    ON receipt_processing_jobs (receipt_id)
    WHERE job_status IN ('QUEUED', 'RUNNING');

CREATE INDEX idx_receipt_processing_jobs_status_updated
    ON receipt_processing_jobs (job_status, updated_at);

CREATE INDEX idx_receipt_confirm_requests_draft_created
    ON receipt_confirm_requests (draft_id, created_at DESC);
