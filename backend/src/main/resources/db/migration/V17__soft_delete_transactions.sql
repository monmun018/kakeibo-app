ALTER TABLE ledger_entries
    ADD COLUMN IF NOT EXISTS deleted_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS delete_batch_id UUID;

CREATE INDEX IF NOT EXISTS idx_ledger_entries_deleted_at
    ON ledger_entries (deleted_at)
    WHERE deleted_at IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_ledger_entries_delete_batch_id
    ON ledger_entries (delete_batch_id)
    WHERE delete_batch_id IS NOT NULL;
