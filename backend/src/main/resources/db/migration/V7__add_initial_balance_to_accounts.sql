ALTER TABLE accounts ADD COLUMN initial_balance NUMERIC(18,2) DEFAULT 0;

-- For existing accounts, we assume the current balance_snapshot was the initial balance
-- (since we didn't have transactions modifying it yet in a reliable way)
UPDATE accounts SET initial_balance = balance_snapshot;
