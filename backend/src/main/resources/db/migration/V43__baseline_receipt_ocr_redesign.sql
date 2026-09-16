-- =============================================================================
-- Migration: V43__baseline_receipt_ocr_redesign.sql
-- Description: Drop legacy receipt v1/v2 schema and establish the 14-table
--              clean receipt OCR processing, draft review, and event streaming schema.
-- =============================================================================

-- Step 1: Drop legacy receipt v1/v2 schema
DROP TABLE IF EXISTS receipt_draft_corrections CASCADE;
DROP TABLE IF EXISTS receipt_confirm_requests CASCADE;
DROP TABLE IF EXISTS receipt_drafts CASCADE;
DROP TABLE IF EXISTS receipt_processing_jobs CASCADE;
DROP TABLE IF EXISTS receipt_sessions CASCADE;

-- Step 2: Create 14 redesigned receipt domain tables

-- 1. receipts: Business root aggregate
CREATE TABLE receipts (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    owner_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    state VARCHAR(32) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    expected_asset_count INT NOT NULL DEFAULT 1,
    active_run_id UUID,
    current_draft_id UUID,
    merchant_summary VARCHAR(255),
    total_summary NUMERIC(18, 2),
    currency_summary VARCHAR(10),
    transaction_date_summary DATE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_receipts_state
        CHECK (state IN ('UPLOADING', 'PROCESSING', 'REVIEW_READY', 'POSTED', 'FAILED', 'CANCELLED'))
);

CREATE INDEX idx_receipts_owner_state_created
    ON receipts (owner_id, state, created_at DESC);

-- 2. receipt_upload_intents: Direct-to-storage presigned upload tracking
CREATE TABLE receipt_upload_intents (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    receipt_id UUID NOT NULL REFERENCES receipts (id) ON DELETE CASCADE,
    ordinal INT NOT NULL,
    staging_key VARCHAR(500) NOT NULL,
    expected_file_name VARCHAR(255) NOT NULL,
    expected_mime_type VARCHAR(100) NOT NULL,
    expected_size_bytes BIGINT NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    status VARCHAR(32) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_receipt_upload_intents_receipt_ordinal
        UNIQUE (receipt_id, ordinal),
    CONSTRAINT chk_receipt_upload_intents_status
        CHECK (status IN ('PENDING', 'COMPLETED', 'EXPIRED', 'FAILED'))
);

-- 3. receipt_assets: Verified immutable uploaded files promoted from staging
CREATE TABLE receipt_assets (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    receipt_id UUID NOT NULL REFERENCES receipts (id) ON DELETE CASCADE,
    ordinal INT NOT NULL,
    object_key VARCHAR(500) NOT NULL,
    sha256_hash VARCHAR(64) NOT NULL,
    mime_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    file_name VARCHAR(255) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_receipt_assets_receipt_ordinal
        UNIQUE (receipt_id, ordinal)
);

-- 4. receipt_pages: Decoded individual pages with dimensions and preview keys
CREATE TABLE receipt_pages (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    asset_id UUID NOT NULL REFERENCES receipt_assets (id) ON DELETE CASCADE,
    receipt_id UUID NOT NULL REFERENCES receipts (id) ON DELETE CASCADE,
    page_number INT NOT NULL,
    receipt_page_ordinal INT NOT NULL,
    preview_key VARCHAR(500),
    width INT NOT NULL DEFAULT 1000,
    height INT NOT NULL DEFAULT 1000,
    transform_rotation INT NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_receipt_pages_asset_page
        UNIQUE (asset_id, page_number)
);

CREATE INDEX idx_receipt_pages_receipt_ordinal
    ON receipt_pages (receipt_id, receipt_page_ordinal);

-- 5. receipt_runs: Async worker execution lifecycle with lease fence
CREATE TABLE receipt_runs (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    receipt_id UUID NOT NULL REFERENCES receipts (id) ON DELETE CASCADE,
    attempt INT NOT NULL DEFAULT 1,
    state VARCHAR(32) NOT NULL,
    stage VARCHAR(32) NOT NULL,
    lease_token VARCHAR(120),
    lease_expires_at TIMESTAMPTZ,
    last_heartbeat_at TIMESTAMPTZ,
    error_code VARCHAR(64),
    error_message TEXT,
    provider_metadata JSONB,
    started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finished_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_receipt_runs_state
        CHECK (state IN ('QUEUED', 'RUNNING', 'SUCCEEDED', 'FAILED', 'TIMED_OUT', 'CANCELLED')),
    CONSTRAINT chk_receipt_runs_stage
        CHECK (stage IN ('QUEUED', 'PREPROCESSING', 'OCR_INFERENCE', 'VLM_INFERENCE', 'STRUCTURING', 'COMPLETED', 'FAILED'))
);

CREATE INDEX idx_receipt_runs_lease
    ON receipt_runs (state, lease_expires_at);

-- 6. receipt_extractions: Immutable machine understanding outputs
CREATE TABLE receipt_extractions (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    run_id UUID NOT NULL UNIQUE REFERENCES receipt_runs (id) ON DELETE CASCADE,
    receipt_id UUID NOT NULL REFERENCES receipts (id) ON DELETE CASCADE,
    schema_version VARCHAR(16) NOT NULL DEFAULT '1.0',
    engine_name VARCHAR(64) NOT NULL,
    structured_data JSONB NOT NULL DEFAULT '{}'::jsonb,
    raw_text TEXT,
    raw_artifact_ref VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 7. receipt_evidence: Bounding box mapping to source document pages
CREATE TABLE receipt_evidence (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    extraction_id UUID NOT NULL REFERENCES receipt_extractions (id) ON DELETE CASCADE,
    receipt_id UUID NOT NULL REFERENCES receipts (id) ON DELETE CASCADE,
    page_id UUID REFERENCES receipt_pages (id) ON DELETE SET NULL,
    field_path VARCHAR(120) NOT NULL,
    box_ymin INT NOT NULL,
    box_xmin INT NOT NULL,
    box_ymax INT NOT NULL,
    box_xmax INT NOT NULL,
    extracted_text TEXT,
    confidence_score NUMERIC(5, 4),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_receipt_evidence_receipt_field
    ON receipt_evidence (receipt_id, field_path);

-- 8. receipt_drafts: User editable review working copy
CREATE TABLE receipt_drafts (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    receipt_id UUID NOT NULL UNIQUE REFERENCES receipts (id) ON DELETE CASCADE,
    extraction_id UUID REFERENCES receipt_extractions (id) ON DELETE SET NULL,
    version BIGINT NOT NULL DEFAULT 0,
    merchant_name VARCHAR(255),
    transaction_date DATE,
    currency VARCHAR(10) NOT NULL DEFAULT 'JPY',
    total_amount NUMERIC(18, 2),
    account_id UUID REFERENCES accounts (id) ON DELETE SET NULL,
    category_id UUID REFERENCES categories (id) ON DELETE SET NULL,
    note TEXT,
    validation_warnings JSONB NOT NULL DEFAULT '[]'::jsonb,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_receipt_drafts_status
        CHECK (status IN ('ACTIVE', 'CONFIRMED'))
);

-- 9. receipt_draft_items: Line items in editable draft
CREATE TABLE receipt_draft_items (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    draft_id UUID NOT NULL REFERENCES receipt_drafts (id) ON DELETE CASCADE,
    ordinal INT NOT NULL,
    label VARCHAR(255) NOT NULL,
    quantity NUMERIC(10, 3) NOT NULL DEFAULT 1,
    unit_price NUMERIC(18, 2),
    amount NUMERIC(18, 2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_receipt_draft_items_ordinal
        UNIQUE (draft_id, ordinal)
);

-- 10. receipt_draft_revisions: Autosave edit history & diff audit trail
CREATE TABLE receipt_draft_revisions (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    draft_id UUID NOT NULL REFERENCES receipt_drafts (id) ON DELETE CASCADE,
    version BIGINT NOT NULL,
    actor_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    patch_data JSONB NOT NULL,
    reason VARCHAR(120),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_receipt_draft_revisions_draft_version
        UNIQUE (draft_id, version)
);

-- 11. receipt_postings: Atomic confirmation record linked to Canonical Ledger transaction
CREATE TABLE receipt_postings (
    receipt_id UUID PRIMARY KEY REFERENCES receipts (id) ON DELETE CASCADE,
    transaction_id UUID NOT NULL UNIQUE REFERENCES transactions (id) ON DELETE RESTRICT,
    confirmed_version BIGINT NOT NULL,
    confirmed_snapshot JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 12. receipt_commands: Idempotency log for receipt mutations
CREATE TABLE receipt_commands (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    owner_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    idempotency_key VARCHAR(120) NOT NULL,
    command_type VARCHAR(64) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    stored_response JSONB,
    status VARCHAR(32) NOT NULL DEFAULT 'STARTED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_receipt_commands_owner_key
        UNIQUE (owner_id, idempotency_key),
    CONSTRAINT chk_receipt_commands_status
        CHECK (status IN ('STARTED', 'SUCCEEDED', 'FAILED'))
);

-- 13. receipt_events: Durable domain outbox and SSE event replay log
CREATE TABLE receipt_events (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    owner_id UUID NOT NULL REFERENCES users (id) ON DELETE CASCADE,
    sequence BIGINT NOT NULL,
    receipt_id UUID NOT NULL REFERENCES receipts (id) ON DELETE CASCADE,
    aggregate_version BIGINT NOT NULL,
    event_type VARCHAR(64) NOT NULL,
    payload JSONB NOT NULL,
    published_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_receipt_events_owner_seq
        UNIQUE (owner_id, sequence)
);

CREATE INDEX idx_receipt_events_owner_seq_created
    ON receipt_events (owner_id, sequence ASC);

-- 14. receipt_event_cursors: Strictly monotonic per-user sequence allocator
CREATE TABLE receipt_event_cursors (
    owner_id UUID PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    last_sequence BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
