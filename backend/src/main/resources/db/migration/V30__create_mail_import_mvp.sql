CREATE TABLE mail_import_connections (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    import_id VARCHAR(20) NOT NULL CHECK (import_id ~ '^[A-Z2-7]{20}$'),
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    rotated_at TIMESTAMPTZ,
    disabled_at TIMESTAMPTZ,
    UNIQUE (import_id)
);
CREATE UNIQUE INDEX uq_mail_import_connection_current_user ON mail_import_connections(user_id) WHERE status <> 'DISABLED' AND status <> 'ROTATED';

CREATE TABLE mail_import_verification_sessions (
    id UUID PRIMARY KEY,
    connection_id UUID NOT NULL REFERENCES mail_import_connections(id) ON DELETE CASCADE,
    message_id VARCHAR(255),
    message_internal_date TIMESTAMPTZ,
    link_fingerprint CHAR(64),
    redirect_nonce_hash CHAR(64),
    redirect_nonce_expires_at TIMESTAMPTZ,
    redirect_nonce_consumed_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    terminal_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    CHECK ((redirect_nonce_hash IS NULL) = (redirect_nonce_expires_at IS NULL))
);

CREATE TABLE mail_import_runs (
    id UUID PRIMARY KEY,
    connection_id UUID NOT NULL REFERENCES mail_import_connections(id) ON DELETE CASCADE,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    range VARCHAR(2) NOT NULL CHECK (range IN ('2w','1m','2m','3m')),
    status VARCHAR(32) NOT NULL CHECK (status IN ('QUEUED','RUNNING','SUCCEEDED','PARTIAL','FAILED_RETRYABLE','FAILED_PERMANENT','TIMED_OUT')),
    received_after TIMESTAMPTZ NOT NULL,
    received_before TIMESTAMPTZ NOT NULL CHECK (received_before > received_after),
    next_page_token TEXT,
    attempt_count INT NOT NULL DEFAULT 0 CHECK (attempt_count BETWEEN 0 AND 3),
    next_attempt_at TIMESTAMPTZ,
    failure_class VARCHAR(32),
    lease_owner UUID,
    lease_until TIMESTAMPTZ,
    lease_generation BIGINT NOT NULL DEFAULT 0,
    deadline_at TIMESTAMPTZ NOT NULL CHECK (deadline_at > received_before),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
CREATE UNIQUE INDEX uq_mail_import_active_run ON mail_import_runs(connection_id) WHERE status IN ('QUEUED','RUNNING','FAILED_RETRYABLE');

CREATE TABLE mail_import_messages (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    external_message_id VARCHAR(255) NOT NULL,
    message_fingerprint CHAR(64) NOT NULL,
    internal_date TIMESTAMPTZ NOT NULL,
    normalized_recipients_json JSONB NOT NULL,
    authentication_evidence_json JSONB NOT NULL,
    outcome VARCHAR(40) NOT NULL,
    failure_code VARCHAR(64),
    audit_expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (user_id,message_fingerprint)
);

CREATE TABLE mail_import_run_items (
    id UUID PRIMARY KEY,
    run_id UUID NOT NULL REFERENCES mail_import_runs(id) ON DELETE CASCADE,
    message_fingerprint CHAR(64) NOT NULL,
    outcome VARCHAR(40) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE(run_id,message_fingerprint)
);

CREATE TABLE mail_import_candidates (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    source_message_id UUID REFERENCES mail_import_messages(id) ON DELETE SET NULL,
    source_message_fingerprint CHAR(64) NOT NULL,
    provider VARCHAR(32) NOT NULL,
    provider_message_type VARCHAR(64) NOT NULL,
    provider_transaction_id VARCHAR(255) NOT NULL,
    amount NUMERIC(19,2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL CHECK (currency='JPY'),
    occurred_at TIMESTAMPTZ NOT NULL,
    transaction_date DATE NOT NULL,
    merchant VARCHAR(255) NOT NULL,
    payment_method VARCHAR(128),
    funding_breakdown_json JSONB NOT NULL DEFAULT '{}'::jsonb,
    note VARCHAR(500),
    account_id UUID REFERENCES accounts(id) ON DELETE SET NULL,
    category_id UUID REFERENCES categories(id) ON DELETE SET NULL,
    posting_status VARCHAR(16) NOT NULL CHECK (posting_status IN ('posted','pending')),
    status VARCHAR(32) NOT NULL,
    defer_reason VARCHAR(64),
    version BIGINT NOT NULL DEFAULT 0,
    confirmation_generation INT NOT NULL DEFAULT 1 CHECK (confirmation_generation > 0),
    active_transaction_id UUID,
    last_confirmed_transaction_id UUID,
    discarded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uq_mail_import_candidate_provider_event
        UNIQUE(user_id,provider,provider_message_type,provider_transaction_id)
);
CREATE INDEX ix_mail_import_candidate_cursor ON mail_import_candidates(user_id,status,transaction_date DESC,created_at DESC,id DESC);
ALTER TABLE mail_import_candidates ADD CONSTRAINT fk_mail_import_candidate_active_transaction FOREIGN KEY (active_transaction_id) REFERENCES transactions(id) ON DELETE SET NULL;
ALTER TABLE mail_import_candidates ADD CONSTRAINT fk_mail_import_candidate_last_transaction FOREIGN KEY (last_confirmed_transaction_id) REFERENCES transactions(id) ON DELETE SET NULL;
CREATE INDEX ix_mail_import_candidate_active_transaction ON mail_import_candidates(active_transaction_id) WHERE active_transaction_id IS NOT NULL;
CREATE INDEX ix_mail_import_run_retry_eligible ON mail_import_runs(next_attempt_at) WHERE status='FAILED_RETRYABLE' AND attempt_count < 3;
CREATE INDEX ix_mail_import_run_history ON mail_import_runs(user_id,created_at DESC);
CREATE INDEX ix_mail_import_verification_expiry ON mail_import_verification_sessions(expires_at) WHERE consumed_at IS NULL;
CREATE UNIQUE INDEX uq_mail_import_redirect_nonce_hash ON mail_import_verification_sessions(redirect_nonce_hash) WHERE redirect_nonce_hash IS NOT NULL;
CREATE INDEX ix_mail_import_message_retention ON mail_import_messages(audit_expires_at);
CREATE INDEX ix_mail_import_discarded_retention ON mail_import_candidates(discarded_at) WHERE status='DISCARDED';
