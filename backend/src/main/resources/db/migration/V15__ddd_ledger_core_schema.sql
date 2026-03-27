CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id),
    account_id UUID NOT NULL REFERENCES accounts (id),
    category_id UUID REFERENCES categories (id),
    entry_type VARCHAR(32) NOT NULL,
    amount NUMERIC(18,2) NOT NULL,
    currency VARCHAR(10) NOT NULL,
    txn_date DATE NOT NULL,
    note VARCHAR(500),
    transfer_group_id UUID,
    reversal_of_entry_id UUID REFERENCES ledger_entries (id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_ledger_entries_user_txn_date
    ON ledger_entries (user_id, txn_date DESC, created_at DESC);

CREATE INDEX idx_ledger_entries_account_txn_date
    ON ledger_entries (account_id, txn_date DESC, created_at DESC);

CREATE INDEX idx_ledger_entries_transfer_group
    ON ledger_entries (transfer_group_id)
    WHERE transfer_group_id IS NOT NULL;

CREATE INDEX idx_ledger_entries_reversal_of
    ON ledger_entries (reversal_of_entry_id)
    WHERE reversal_of_entry_id IS NOT NULL;

CREATE TABLE ledger_commands (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users (id),
    command_key VARCHAR(120) NOT NULL,
    command_type VARCHAR(40) NOT NULL,
    result_entry_ids TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_ledger_commands_user_key UNIQUE (user_id, command_key)
);

CREATE TABLE outbox_events (
    event_id UUID PRIMARY KEY,
    event_type VARCHAR(120) NOT NULL,
    routing_key VARCHAR(120) NOT NULL,
    aggregate_id UUID NOT NULL,
    user_id UUID NOT NULL REFERENCES users (id),
    payload_json TEXT NOT NULL,
    status VARCHAR(20) NOT NULL,
    retry_count INT NOT NULL DEFAULT 0,
    published_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_outbox_events_status_created
    ON outbox_events (status, created_at);

CREATE TABLE transaction_read_model (
    entry_id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES users (id),
    account_id UUID NOT NULL REFERENCES accounts (id),
    category_id UUID REFERENCES categories (id),
    type VARCHAR(20) NOT NULL,
    amount NUMERIC(18,2) NOT NULL,
    currency VARCHAR(10) NOT NULL,
    txn_date DATE NOT NULL,
    note VARCHAR(500),
    transfer_group_id UUID,
    created_at TIMESTAMPTZ NOT NULL
);

CREATE INDEX idx_trm_user_txn_date
    ON transaction_read_model (user_id, txn_date DESC, created_at DESC);

CREATE INDEX idx_trm_user_account_txn_date
    ON transaction_read_model (user_id, account_id, txn_date DESC, created_at DESC);

CREATE INDEX idx_trm_user_category_txn_date
    ON transaction_read_model (user_id, category_id, txn_date DESC, created_at DESC);

CREATE INDEX idx_trm_user_type_txn_date
    ON transaction_read_model (user_id, type, txn_date DESC, created_at DESC);

CREATE TABLE account_balance_read_model (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    user_id UUID NOT NULL REFERENCES users (id),
    account_id UUID NOT NULL REFERENCES accounts (id),
    currency VARCHAR(10) NOT NULL,
    balance NUMERIC(18,2) NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_abrm_user_account UNIQUE (user_id, account_id)
);

CREATE TABLE projection_checkpoint (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    event_id UUID NOT NULL,
    consumer_name VARCHAR(120) NOT NULL,
    processed_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT ux_projection_checkpoint UNIQUE (event_id, consumer_name)
);

ALTER TABLE ledger_entries
    ADD CONSTRAINT ck_ledger_entries_type_amount_sign CHECK (
        (entry_type IN ('INCOME', 'TRANSFER_IN', 'OPENING_BALANCE') AND amount >= 0)
        OR (entry_type IN ('EXPENSE', 'TRANSFER_OUT') AND amount <= 0)
        OR (entry_type IN ('ADJUSTMENT', 'REVERSAL'))
    );

INSERT INTO ledger_entries (
    id,
    user_id,
    account_id,
    category_id,
    entry_type,
    amount,
    currency,
    txn_date,
    note,
    transfer_group_id,
    reversal_of_entry_id,
    created_at
)
SELECT
    t.id,
    t.user_id,
    t.account_id,
    t.category_id,
    CASE
        WHEN t.type IS NOT NULL THEN UPPER(t.type)
        WHEN t.transfer_group_id IS NOT NULL AND t.amount < 0 THEN 'TRANSFER_OUT'
        WHEN t.transfer_group_id IS NOT NULL AND t.amount >= 0 THEN 'TRANSFER_IN'
        WHEN t.amount < 0 THEN 'EXPENSE'
        ELSE 'INCOME'
    END,
    t.amount,
    t.currency,
    t.txn_date,
    t.note,
    t.transfer_group_id,
    t.reversal_of_transaction_id,
    COALESCE(t.created_at, NOW())
FROM transactions t
WHERE NOT EXISTS (
    SELECT 1 FROM ledger_entries le WHERE le.id = t.id
);

WITH visible_entries AS (
    SELECT le.*,
           CASE
               WHEN le.entry_type IN ('TRANSFER_IN', 'TRANSFER_OUT') THEN 'transfer'
               WHEN le.entry_type = 'EXPENSE' THEN 'expense'
               WHEN le.entry_type = 'INCOME' THEN 'income'
               WHEN le.entry_type = 'ADJUSTMENT' AND le.amount < 0 THEN 'expense'
               WHEN le.entry_type = 'ADJUSTMENT' AND le.amount >= 0 THEN 'income'
               ELSE 'income'
           END AS read_type
    FROM ledger_entries le
    WHERE le.reversal_of_entry_id IS NULL
      AND le.entry_type <> 'REVERSAL'
      AND NOT EXISTS (
          SELECT 1
          FROM ledger_entries rev
          WHERE rev.reversal_of_entry_id = le.id
      )
)
INSERT INTO transaction_read_model (
    entry_id,
    user_id,
    account_id,
    category_id,
    type,
    amount,
    currency,
    txn_date,
    note,
    transfer_group_id,
    created_at
)
SELECT
    ve.id,
    ve.user_id,
    ve.account_id,
    ve.category_id,
    ve.read_type,
    ve.amount,
    ve.currency,
    ve.txn_date,
    ve.note,
    ve.transfer_group_id,
    ve.created_at
FROM visible_entries ve
ON CONFLICT (entry_id) DO NOTHING;

INSERT INTO account_balance_read_model (
    user_id,
    account_id,
    currency,
    balance,
    updated_at
)
SELECT
    trm.user_id,
    trm.account_id,
    MIN(trm.currency),
    COALESCE(SUM(trm.amount), 0),
    NOW()
FROM transaction_read_model trm
GROUP BY trm.user_id, trm.account_id
ON CONFLICT (user_id, account_id)
DO UPDATE SET
    currency = EXCLUDED.currency,
    balance = EXCLUDED.balance,
    updated_at = NOW();

UPDATE accounts a
SET balance_snapshot = abrm.balance,
    updated_at = NOW()
FROM account_balance_read_model abrm
WHERE abrm.account_id = a.id;
