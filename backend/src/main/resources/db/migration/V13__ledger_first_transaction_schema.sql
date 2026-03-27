ALTER TABLE transactions
    ADD COLUMN IF NOT EXISTS type VARCHAR(32),
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(120),
    ADD COLUMN IF NOT EXISTS reversal_of_transaction_id UUID REFERENCES transactions (id);

UPDATE transactions
SET type = CASE
    WHEN transfer_group_id IS NOT NULL AND amount < 0 THEN 'TRANSFER_OUT'
    WHEN transfer_group_id IS NOT NULL AND amount >= 0 THEN 'TRANSFER_IN'
    WHEN amount < 0 THEN 'EXPENSE'
    ELSE 'INCOME'
END
WHERE type IS NULL;

ALTER TABLE transactions
    DROP CONSTRAINT IF EXISTS ck_transactions_type_amount_sign;

ALTER TABLE transactions
    ADD CONSTRAINT ck_transactions_type_amount_sign CHECK (
        type IS NULL
        OR (type IN ('INCOME', 'TRANSFER_IN', 'OPENING_BALANCE') AND amount >= 0)
        OR (type IN ('EXPENSE', 'TRANSFER_OUT') AND amount <= 0)
        OR (type IN ('ADJUSTMENT', 'REVERSAL'))
    );

CREATE INDEX IF NOT EXISTS idx_transactions_account_txn_created
    ON transactions (account_id, txn_date, created_at DESC);

CREATE UNIQUE INDEX IF NOT EXISTS ux_transactions_user_idempotency
    ON transactions (user_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_transactions_reversal_of
    ON transactions (reversal_of_transaction_id)
    WHERE reversal_of_transaction_id IS NOT NULL;
