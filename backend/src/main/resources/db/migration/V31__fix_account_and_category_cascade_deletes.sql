-- Align account and category foreign key deletion cascading rules

-- 1. Cascade delete transaction import sessions when their account is deleted
ALTER TABLE transaction_import_sessions
    DROP CONSTRAINT IF EXISTS transaction_import_sessions_account_id_fkey,
    ADD CONSTRAINT transaction_import_sessions_account_id_fkey
        FOREIGN KEY (account_id) REFERENCES accounts (id) ON DELETE CASCADE;

-- 2. Nullify import_session_id in transaction_source_metadata when import session is deleted
ALTER TABLE transaction_source_metadata
    DROP CONSTRAINT IF EXISTS transaction_source_metadata_import_session_id_fkey,
    ADD CONSTRAINT transaction_source_metadata_import_session_id_fkey
        FOREIGN KEY (import_session_id) REFERENCES transaction_import_sessions (id) ON DELETE SET NULL;

-- 3. Cascade delete budgets when their category is deleted
ALTER TABLE budgets
    DROP CONSTRAINT IF EXISTS budgets_category_id_fkey,
    ADD CONSTRAINT budgets_category_id_fkey
        FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE CASCADE;

-- 4. Cascade delete monthly category snapshots when their category is deleted
ALTER TABLE monthly_category_snapshots
    DROP CONSTRAINT IF EXISTS monthly_category_snapshots_category_id_fkey,
    ADD CONSTRAINT monthly_category_snapshots_category_id_fkey
        FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE CASCADE;

-- 5. Set parent_id to NULL on child categories when their parent category is deleted
ALTER TABLE categories
    DROP CONSTRAINT IF EXISTS categories_parent_id_fkey,
    ADD CONSTRAINT categories_parent_id_fkey
        FOREIGN KEY (parent_id) REFERENCES categories (id) ON DELETE SET NULL;

-- 6. Set category_suggested_id to NULL on receipt_sessions when category is deleted
ALTER TABLE receipt_sessions
    DROP CONSTRAINT IF EXISTS receipt_sessions_category_suggested_id_fkey,
    ADD CONSTRAINT receipt_sessions_category_suggested_id_fkey
        FOREIGN KEY (category_suggested_id) REFERENCES categories (id) ON DELETE SET NULL;

-- 7. Set category_id to NULL on receipt_drafts when category is deleted
ALTER TABLE receipt_drafts
    DROP CONSTRAINT IF EXISTS receipt_drafts_category_id_fkey,
    ADD CONSTRAINT receipt_drafts_category_id_fkey
        FOREIGN KEY (category_id) REFERENCES categories (id) ON DELETE SET NULL;
