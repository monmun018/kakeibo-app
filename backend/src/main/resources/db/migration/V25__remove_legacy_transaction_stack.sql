DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.tables
        WHERE table_schema = 'public'
          AND table_name = 'ledger_commands'
    ) AND NOT EXISTS (
        SELECT 1
        FROM information_schema.tables
        WHERE table_schema = 'public'
          AND table_name = 'transaction_commands'
    ) THEN
        ALTER TABLE ledger_commands RENAME TO transaction_commands;
    END IF;
END $$;

ALTER TABLE IF EXISTS transaction_commands
    ADD COLUMN IF NOT EXISTS result_transaction_id UUID;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM information_schema.columns
        WHERE table_schema = 'public'
          AND table_name = 'transaction_commands'
          AND column_name = 'result_entry_ids'
    ) THEN
        UPDATE transaction_commands
        SET result_transaction_id = COALESCE(
            result_transaction_id,
            NULLIF(split_part(result_entry_ids, ',', 1), '')::uuid
        )
        WHERE result_transaction_id IS NULL;

        ALTER TABLE transaction_commands
            ALTER COLUMN result_transaction_id SET NOT NULL;

        ALTER TABLE transaction_commands
            DROP COLUMN result_entry_ids;
    END IF;
END $$;

DO $$
BEGIN
    IF EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'ux_ledger_commands_user_key'
    ) THEN
        ALTER TABLE transaction_commands
            RENAME CONSTRAINT ux_ledger_commands_user_key TO ux_transaction_commands_user_key;
    END IF;
END $$;

DROP TABLE IF EXISTS ledger_entries CASCADE;
DROP TABLE IF EXISTS transaction_read_model CASCADE;
DROP TABLE IF EXISTS account_balance_read_model CASCADE;
DROP TABLE IF EXISTS projection_checkpoint CASCADE;

ALTER TABLE transactions
    DROP COLUMN IF EXISTS transfer_group_id;

ALTER TABLE accounts
    DROP COLUMN IF EXISTS balance_snapshot,
    DROP COLUMN IF EXISTS initial_balance;
