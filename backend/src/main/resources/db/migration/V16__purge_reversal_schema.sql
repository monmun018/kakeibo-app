ALTER TABLE ledger_entries
    DROP CONSTRAINT IF EXISTS ck_ledger_entries_type_amount_sign;

-- Normalize legacy reversal/invalid rows before tightening constraints.
UPDATE ledger_entries
SET entry_type = 'ADJUSTMENT'
WHERE entry_type IS NULL
   OR entry_type NOT IN ('INCOME', 'TRANSFER_IN', 'OPENING_BALANCE', 'EXPENSE', 'TRANSFER_OUT', 'ADJUSTMENT');

UPDATE ledger_entries
SET amount = ABS(amount)
WHERE entry_type IN ('INCOME', 'TRANSFER_IN', 'OPENING_BALANCE')
  AND amount < 0;

UPDATE ledger_entries
SET amount = -ABS(amount)
WHERE entry_type IN ('EXPENSE', 'TRANSFER_OUT')
  AND amount > 0;

DROP INDEX IF EXISTS idx_ledger_entries_reversal_of;

ALTER TABLE ledger_entries
    DROP COLUMN IF EXISTS reversal_of_entry_id;

ALTER TABLE ledger_entries
    ADD CONSTRAINT ck_ledger_entries_type_amount_sign CHECK (
        (entry_type IN ('INCOME', 'TRANSFER_IN', 'OPENING_BALANCE') AND amount >= 0)
        OR (entry_type IN ('EXPENSE', 'TRANSFER_OUT') AND amount <= 0)
        OR (entry_type IN ('ADJUSTMENT'))
    );

-- Purge legacy reversal type in transactions and keep type/amount consistent.
UPDATE transactions
SET type = 'ADJUSTMENT'
WHERE type IS NOT NULL
  AND type NOT IN ('OPENING_BALANCE', 'INCOME', 'EXPENSE', 'TRANSFER_IN', 'TRANSFER_OUT', 'ADJUSTMENT');

UPDATE transactions
SET amount = ABS(amount)
WHERE type IN ('INCOME', 'TRANSFER_IN', 'OPENING_BALANCE')
  AND amount < 0;

UPDATE transactions
SET amount = -ABS(amount)
WHERE type IN ('EXPENSE', 'TRANSFER_OUT')
  AND amount > 0;

ALTER TABLE transactions
    DROP CONSTRAINT IF EXISTS ck_transactions_type_amount_sign;

ALTER TABLE transactions
    ADD CONSTRAINT ck_transactions_type_amount_sign CHECK (
        type IS NULL
        OR (type IN ('INCOME', 'TRANSFER_IN', 'OPENING_BALANCE') AND amount >= 0)
        OR (type IN ('EXPENSE', 'TRANSFER_OUT') AND amount <= 0)
        OR (type IN ('ADJUSTMENT'))
    );

ALTER TABLE transactions
    DROP COLUMN IF EXISTS reversal_of_transaction_id;
