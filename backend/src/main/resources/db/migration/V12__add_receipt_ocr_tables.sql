CREATE TABLE receipts (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users (id),
    status VARCHAR(30) NOT NULL,
    uploaded_files_json TEXT NOT NULL,
    ocr_text TEXT,
    ocr_engine VARCHAR(60),
    ocr_version VARCHAR(60),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE receipt_parse_jobs (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    receipt_id UUID NOT NULL REFERENCES receipts (id),
    status VARCHAR(30) NOT NULL,
    llm_model VARCHAR(80),
    prompt_version VARCHAR(40),
    raw_llm_output TEXT,
    parsed_json TEXT,
    confidence_score NUMERIC(5, 4),
    error_message TEXT,
    started_at TIMESTAMPTZ,
    finished_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE transaction_drafts (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users (id),
    receipt_id UUID REFERENCES receipts (id),
    merchant_name VARCHAR(160),
    purchased_at DATE,
    currency VARCHAR(10),
    subtotal NUMERIC(18, 2),
    tax NUMERIC(18, 2),
    total NUMERIC(18, 2),
    category_suggested_id UUID REFERENCES categories (id),
    items_json TEXT,
    parse_warnings_json TEXT,
    confidence_score NUMERIC(5, 4),
    is_confirmed BOOLEAN NOT NULL DEFAULT FALSE,
    confirmed_transaction_id UUID REFERENCES transactions (id),
    confirmed_at TIMESTAMPTZ,
    lock_version INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE draft_confirm_requests (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    draft_id UUID NOT NULL REFERENCES transaction_drafts (id),
    user_id UUID NOT NULL REFERENCES users (id),
    idempotency_key VARCHAR(120) NOT NULL,
    status VARCHAR(20) NOT NULL,
    response_payload TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (user_id, draft_id, idempotency_key)
);

CREATE TABLE receipt_feedbacks (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    receipt_id UUID NOT NULL REFERENCES receipts (id),
    user_id UUID NOT NULL REFERENCES users (id),
    wrong_field VARCHAR(80) NOT NULL,
    corrected_value TEXT,
    note TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE transactions
    ADD COLUMN IF NOT EXISTS receipt_id UUID REFERENCES receipts (id),
    ADD COLUMN IF NOT EXISTS source_draft_id UUID REFERENCES transaction_drafts (id);

CREATE UNIQUE INDEX IF NOT EXISTS ux_transactions_source_draft
    ON transactions (source_draft_id)
    WHERE source_draft_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_receipts_user_created
    ON receipts (user_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_receipt_parse_jobs_receipt_created
    ON receipt_parse_jobs (receipt_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_receipt_parse_jobs_status_started
    ON receipt_parse_jobs (status, started_at);
CREATE INDEX IF NOT EXISTS idx_transaction_drafts_user_confirmed
    ON transaction_drafts (user_id, is_confirmed, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_draft_confirm_requests_draft_created
    ON draft_confirm_requests (draft_id, created_at DESC);
