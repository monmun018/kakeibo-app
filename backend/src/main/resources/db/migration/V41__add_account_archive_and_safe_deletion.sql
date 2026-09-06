-- Step 1: Add archived_at column to accounts
ALTER TABLE accounts ADD COLUMN archived_at TIMESTAMPTZ NULL;
CREATE INDEX idx_accounts_user_archived ON accounts (user_id, archived_at);

-- Step 2: Add origin columns to transactions
ALTER TABLE transactions
    ADD COLUMN origin_kind VARCHAR(32) NOT NULL DEFAULT 'regular',
    ADD COLUMN origin_account_id UUID NULL,
    ADD COLUMN origin_account_name VARCHAR(255) NULL,
    ADD COLUMN origin_transfer_direction VARCHAR(8) NULL,
    ADD COLUMN origin_operation_id UUID NULL,
    ADD COLUMN origin_converted_at TIMESTAMPTZ NULL;

CREATE INDEX idx_transactions_user_origin ON transactions (user_id, origin_kind);

-- Step 3: Create account deletion operations table
CREATE TABLE account_deletion_operations (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    account_id UUID NOT NULL,
    idempotency_key VARCHAR(128) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    preview_revision VARCHAR(64) NOT NULL,
    transfer_policy VARCHAR(32) NOT NULL,
    backup_job_id UUID NULL,
    backup_acknowledged_at TIMESTAMPTZ NULL,
    backup_skipped_at TIMESTAMPTZ NULL,
    counts_json TEXT NOT NULL,
    completed_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ux_account_deletion_user_key UNIQUE (user_id, idempotency_key)
);

CREATE INDEX idx_account_deletion_user ON account_deletion_operations (user_id);

-- Step 4: Relax FKs blocking hard-delete on receipt sessions and csv import sessions
ALTER TABLE receipt_sessions
    DROP CONSTRAINT IF EXISTS receipt_sessions_confirmed_transaction_id_fkey,
    ADD CONSTRAINT receipt_sessions_confirmed_transaction_id_fkey
        FOREIGN KEY (confirmed_transaction_id) REFERENCES transactions(id) ON DELETE SET NULL;

ALTER TABLE receipt_confirm_requests
    DROP CONSTRAINT IF EXISTS receipt_confirm_requests_transaction_id_fkey,
    ADD CONSTRAINT receipt_confirm_requests_transaction_id_fkey
        FOREIGN KEY (transaction_id) REFERENCES transactions(id) ON DELETE SET NULL;

ALTER TABLE csv_import_sessions
    DROP CONSTRAINT IF EXISTS csv_import_sessions_target_account_id_fkey,
    ADD CONSTRAINT csv_import_sessions_target_account_id_fkey
        FOREIGN KEY (target_account_id) REFERENCES accounts(id) ON DELETE SET NULL;
