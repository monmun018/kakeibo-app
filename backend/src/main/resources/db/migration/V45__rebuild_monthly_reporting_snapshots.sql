-- Rebuild all monthly currency and category reporting snapshots from active ledger transactions
-- to heal any historical drift caused by manual edits, imports, category updates, or restores.

DELETE FROM monthly_category_snapshots;
DELETE FROM monthly_currency_snapshots;

INSERT INTO monthly_currency_snapshots (
    id,
    user_id,
    snapshot_month,
    currency,
    income_total,
    expense_total,
    transfer_count,
    transaction_count,
    created_at,
    updated_at
)
SELECT
    uuid_generate_v4(),
    ledger.user_id,
    ledger.snapshot_month,
    ledger.currency,
    COALESCE(SUM(CASE WHEN ledger.normalized_type = 'INCOME' THEN ledger.amount ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN ledger.normalized_type = 'EXPENSE' THEN ABS(ledger.amount) ELSE 0 END), 0),
    COALESCE(SUM(CASE WHEN ledger.normalized_type = 'TRANSFER' THEN 1 ELSE 0 END), 0),
    COUNT(*),
    NOW(),
    NOW()
FROM (
    SELECT
        t.user_id,
        DATE_TRUNC('month', t.txn_date)::date AS snapshot_month,
        t.currency,
        t.amount,
        CASE
            WHEN LOWER(t.type) = 'transfer' THEN 'TRANSFER'
            WHEN LOWER(t.type) = 'expense' THEN 'EXPENSE'
            ELSE 'INCOME'
        END AS normalized_type
    FROM transactions t
    WHERE t.deleted_at IS NULL
      AND (t.origin_kind IS NULL OR t.origin_kind != 'account_deletion_transfer')
) ledger
GROUP BY ledger.user_id, ledger.snapshot_month, ledger.currency;

INSERT INTO monthly_category_snapshots (
    id,
    user_id,
    snapshot_month,
    currency,
    category_id,
    category_name,
    category_type,
    total_amount,
    transaction_count,
    created_at,
    updated_at
)
SELECT
    uuid_generate_v4(),
    ledger.user_id,
    ledger.snapshot_month,
    ledger.currency,
    ledger.category_id,
    MAX(ledger.category_name),
    MAX(ledger.category_type),
    COALESCE(SUM(ledger.amount), 0),
    COUNT(*),
    NOW(),
    NOW()
FROM (
    SELECT
        t.user_id,
        DATE_TRUNC('month', t.txn_date)::date AS snapshot_month,
        t.currency,
        t.category_id,
        t.amount,
        COALESCE(c.name, 'Unknown') AS category_name,
        LOWER(COALESCE(
            c.type,
            CASE WHEN LOWER(t.type) = 'expense' THEN 'expense' ELSE 'income' END
        )) AS category_type
    FROM transactions t
    LEFT JOIN categories c ON c.id = t.category_id
    WHERE t.deleted_at IS NULL
      AND (t.origin_kind IS NULL OR t.origin_kind != 'account_deletion_transfer')
      AND t.category_id IS NOT NULL
      AND LOWER(t.type) <> 'transfer'
) ledger
GROUP BY ledger.user_id, ledger.snapshot_month, ledger.currency, ledger.category_id;
