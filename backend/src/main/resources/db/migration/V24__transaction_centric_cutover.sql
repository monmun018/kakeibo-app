ALTER TABLE accounts
    ADD COLUMN IF NOT EXISTS starting_balance NUMERIC(18,2) NOT NULL DEFAULT 0,
    ADD COLUMN IF NOT EXISTS starting_balance_at DATE,
    ADD COLUMN IF NOT EXISTS current_balance NUMERIC(18,2) NOT NULL DEFAULT 0;

UPDATE accounts
SET starting_balance = CASE
        WHEN COALESCE(initial_balance, 0) <> 0 THEN initial_balance
        ELSE COALESCE(balance_snapshot, 0)
    END,
    starting_balance_at = COALESCE(starting_balance_at, created_at::date),
    current_balance = COALESCE(balance_snapshot, initial_balance, 0);

ALTER TABLE transactions
    ADD COLUMN IF NOT EXISTS to_account_id UUID REFERENCES accounts (id),
    ADD COLUMN IF NOT EXISTS counterparty_name VARCHAR(255),
    ADD COLUMN IF NOT EXISTS posting_status VARCHAR(20) NOT NULL DEFAULT 'posted',
    ADD COLUMN IF NOT EXISTS is_user_edited BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ;

ALTER TABLE transactions
    DROP CONSTRAINT IF EXISTS ck_transactions_type_amount_sign;

CREATE INDEX IF NOT EXISTS idx_transactions_user_txn_created
    ON transactions (user_id, txn_date DESC, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_transactions_deleted_at
    ON transactions (deleted_at)
    WHERE deleted_at IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_transactions_to_account
    ON transactions (to_account_id)
    WHERE to_account_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS transaction_source_metadata (
    id UUID PRIMARY KEY DEFAULT uuid_generate_v4(),
    transaction_id UUID NOT NULL UNIQUE REFERENCES transactions (id) ON DELETE CASCADE,
    source_type VARCHAR(32) NOT NULL,
    provider VARCHAR(120),
    provider_account_ref VARCHAR(255),
    provider_transaction_id VARCHAR(255),
    provider_pending_id VARCHAR(255),
    import_session_id UUID REFERENCES transaction_import_sessions (id),
    source_file_hash VARCHAR(128),
    source_row_hash VARCHAR(128),
    dedupe_key VARCHAR(255),
    raw_payload_json TEXT,
    first_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_transaction_source_metadata_source_type
    ON transaction_source_metadata (source_type);

CREATE INDEX IF NOT EXISTS idx_transaction_source_metadata_provider_tx
    ON transaction_source_metadata (provider, provider_transaction_id)
    WHERE provider_transaction_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_transaction_source_metadata_dedupe_key
    ON transaction_source_metadata (dedupe_key)
    WHERE dedupe_key IS NOT NULL;

WITH transfer_pairs AS (
    SELECT
        transfer_group_id,
        COALESCE(
            (ARRAY_REMOVE(ARRAY_AGG(CASE WHEN amount < 0 OR UPPER(COALESCE(type, '')) = 'TRANSFER_OUT' THEN id END), NULL))[1],
            (ARRAY_REMOVE(ARRAY_AGG(CASE WHEN amount >= 0 OR UPPER(COALESCE(type, '')) = 'TRANSFER_IN' THEN id END), NULL))[1]
        ) AS canonical_id,
        (ARRAY_REMOVE(ARRAY_AGG(CASE WHEN amount < 0 OR UPPER(COALESCE(type, '')) = 'TRANSFER_OUT' THEN account_id END), NULL))[1] AS from_account_id,
        (ARRAY_REMOVE(ARRAY_AGG(CASE WHEN amount >= 0 OR UPPER(COALESCE(type, '')) = 'TRANSFER_IN' THEN account_id END), NULL))[1] AS to_account_id,
        MAX(ABS(amount)) AS transfer_amount,
        MAX(created_at) AS latest_created_at
    FROM transactions
    WHERE transfer_group_id IS NOT NULL
    GROUP BY transfer_group_id
),
transfer_peers AS (
    SELECT
        t.id,
        p.canonical_id,
        p.from_account_id,
        p.to_account_id,
        p.transfer_amount
    FROM transactions t
    JOIN transfer_pairs p ON p.transfer_group_id = t.transfer_group_id
)
UPDATE transactions t
SET account_id = COALESCE(p.from_account_id, t.account_id),
    to_account_id = COALESCE(p.to_account_id, t.to_account_id),
    category_id = NULL,
    type = 'transfer',
    amount = COALESCE(p.transfer_amount, ABS(t.amount)),
    posting_status = 'posted'
FROM transfer_peers p
WHERE t.id = p.canonical_id;

WITH transfer_pairs AS (
    SELECT
        transfer_group_id,
        COALESCE(
            (ARRAY_REMOVE(ARRAY_AGG(CASE WHEN amount < 0 OR UPPER(COALESCE(type, '')) = 'TRANSFER_OUT' THEN id END), NULL))[1],
            (ARRAY_REMOVE(ARRAY_AGG(CASE WHEN amount >= 0 OR UPPER(COALESCE(type, '')) = 'TRANSFER_IN' THEN id END), NULL))[1]
        ) AS canonical_id
    FROM transactions
    WHERE transfer_group_id IS NOT NULL
    GROUP BY transfer_group_id
)
DELETE FROM transactions t
USING transfer_pairs p
WHERE t.transfer_group_id = p.transfer_group_id
  AND t.id <> p.canonical_id;

INSERT INTO transactions (
    id,
    user_id,
    account_id,
    category_id,
    amount,
    type,
    currency,
    txn_date,
    note,
    transfer_group_id,
    idempotency_key,
    created_at,
    updated_at,
    posting_status,
    is_user_edited,
    deleted_at
)
SELECT
    le.id,
    le.user_id,
    le.account_id,
    le.category_id,
    ABS(le.amount),
    CASE
        WHEN le.entry_type IN ('TRANSFER_IN', 'TRANSFER_OUT') THEN 'transfer'
        WHEN le.entry_type = 'EXPENSE' OR (le.entry_type = 'ADJUSTMENT' AND le.amount < 0) THEN 'expense'
        ELSE 'income'
    END,
    le.currency,
    le.txn_date,
    le.note,
    le.transfer_group_id,
    NULL,
    COALESCE(le.created_at, NOW()),
    COALESCE(le.created_at, NOW()),
    'posted',
    FALSE,
    le.deleted_at
FROM ledger_entries le
WHERE le.entry_type <> 'OPENING_BALANCE'
  AND NOT EXISTS (
      SELECT 1
      FROM transactions t
      WHERE t.id = le.id
  )
  AND NOT (
      le.transfer_group_id IS NOT NULL
      AND EXISTS (
          SELECT 1
          FROM transactions tx
          WHERE tx.transfer_group_id = le.transfer_group_id
      )
  );

WITH ledger_transfer_pairs AS (
    SELECT
        transfer_group_id,
        COALESCE(
            (ARRAY_REMOVE(ARRAY_AGG(CASE WHEN entry_type = 'TRANSFER_OUT' THEN id END), NULL))[1],
            (ARRAY_REMOVE(ARRAY_AGG(CASE WHEN entry_type = 'TRANSFER_IN' THEN id END), NULL))[1]
        ) AS canonical_id,
        (ARRAY_REMOVE(ARRAY_AGG(CASE WHEN entry_type = 'TRANSFER_OUT' THEN account_id END), NULL))[1] AS from_account_id,
        (ARRAY_REMOVE(ARRAY_AGG(CASE WHEN entry_type = 'TRANSFER_IN' THEN account_id END), NULL))[1] AS to_account_id,
        MAX(ABS(amount)) AS transfer_amount,
        (ARRAY_AGG(user_id))[1] AS user_id,
        MAX(currency) AS currency,
        MAX(txn_date) AS txn_date,
        MAX(note) AS note,
        MAX(created_at) AS created_at,
        MAX(deleted_at) AS deleted_at
    FROM ledger_entries
    WHERE transfer_group_id IS NOT NULL
    GROUP BY transfer_group_id
)
INSERT INTO transactions (
    id,
    user_id,
    account_id,
    to_account_id,
    amount,
    type,
    currency,
    txn_date,
    note,
    transfer_group_id,
    created_at,
    updated_at,
    posting_status,
    is_user_edited,
    deleted_at
)
SELECT
    canonical_id,
    user_id,
    from_account_id,
    to_account_id,
    transfer_amount,
    'transfer',
    currency,
    txn_date,
    note,
    transfer_group_id,
    COALESCE(created_at, NOW()),
    COALESCE(created_at, NOW()),
    'posted',
    FALSE,
    deleted_at
FROM ledger_transfer_pairs lp
WHERE canonical_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1
      FROM transactions t
      WHERE t.transfer_group_id = lp.transfer_group_id
         OR t.id = lp.canonical_id
  );

WITH opening_balances AS (
    SELECT
        account_id,
        SUM(ABS(amount)) AS opening_balance
    FROM ledger_entries
    WHERE entry_type = 'OPENING_BALANCE'
      AND deleted_at IS NULL
    GROUP BY account_id
)
UPDATE accounts a
SET starting_balance = CASE
        WHEN COALESCE(a.initial_balance, 0) <> 0 THEN a.initial_balance
        WHEN COALESCE(ob.opening_balance, 0) <> 0 THEN ob.opening_balance
        ELSE COALESCE(a.starting_balance, 0)
    END,
    starting_balance_at = COALESCE(a.starting_balance_at, a.created_at::date)
FROM opening_balances ob
WHERE a.id = ob.account_id;

DELETE FROM transactions
WHERE UPPER(COALESCE(type, '')) = 'OPENING_BALANCE';

UPDATE transactions
SET type = CASE
        WHEN UPPER(COALESCE(type, '')) IN ('TRANSFER_IN', 'TRANSFER_OUT', 'TRANSFER') OR transfer_group_id IS NOT NULL THEN 'transfer'
        WHEN UPPER(COALESCE(type, '')) = 'EXPENSE' THEN 'expense'
        WHEN UPPER(COALESCE(type, '')) = 'OPENING_BALANCE' THEN 'income'
        ELSE 'income'
    END,
    amount = ABS(amount),
    posting_status = COALESCE(NULLIF(LOWER(posting_status), ''), 'posted');

INSERT INTO transaction_source_metadata (
    transaction_id,
    source_type,
    provider,
    provider_transaction_id,
    raw_payload_json,
    first_seen_at,
    last_seen_at
)
SELECT
    rs.confirmed_transaction_id,
    'receipt',
    'receipt_ocr',
    rs.id::text,
    NULL,
    COALESCE(rs.created_at, NOW()),
    COALESCE(rs.updated_at, rs.created_at, NOW())
FROM receipt_sessions rs
WHERE rs.confirmed_transaction_id IS NOT NULL
  AND NOT EXISTS (
      SELECT 1
      FROM transaction_source_metadata tsm
      WHERE tsm.transaction_id = rs.confirmed_transaction_id
  );

WITH transaction_effects AS (
    SELECT
        account_id,
        SUM(effect_amount) AS effect_total
    FROM (
        SELECT
            t.account_id,
            CASE
                WHEN t.type = 'expense' THEN -t.amount
                ELSE t.amount
            END AS effect_amount
        FROM transactions t
        WHERE t.deleted_at IS NULL
          AND t.type IN ('income', 'expense')

        UNION ALL

        SELECT
            t.account_id,
            -t.amount
        FROM transactions t
        WHERE t.deleted_at IS NULL
          AND t.type = 'transfer'

        UNION ALL

        SELECT
            t.to_account_id,
            t.amount
        FROM transactions t
        WHERE t.deleted_at IS NULL
          AND t.type = 'transfer'
          AND t.to_account_id IS NOT NULL
    ) effects
    GROUP BY account_id
)
UPDATE accounts a
SET current_balance = COALESCE(a.starting_balance, 0) + COALESCE(te.effect_total, 0),
    updated_at = NOW()
FROM transaction_effects te
WHERE a.id = te.account_id;

UPDATE accounts
SET current_balance = COALESCE(starting_balance, 0)
WHERE id NOT IN (
    SELECT DISTINCT account_id
    FROM transactions
    WHERE deleted_at IS NULL
    UNION
    SELECT DISTINCT to_account_id
    FROM transactions
    WHERE deleted_at IS NULL
      AND to_account_id IS NOT NULL
);

ALTER TABLE transactions
    ADD CONSTRAINT ck_transactions_type_amount_sign CHECK (
        type IS NULL
        OR (LOWER(type) IN ('income', 'expense', 'transfer') AND amount >= 0)
    );
