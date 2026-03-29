DROP INDEX IF EXISTS ux_transactions_source_draft;

ALTER TABLE transactions
    DROP COLUMN IF EXISTS source_draft_id,
    DROP COLUMN IF EXISTS receipt_id;

DROP TABLE IF EXISTS receipt_feedbacks CASCADE;
DROP TABLE IF EXISTS draft_confirm_requests CASCADE;
DROP TABLE IF EXISTS transaction_drafts CASCADE;
DROP TABLE IF EXISTS receipt_parse_jobs CASCADE;
DROP TABLE IF EXISTS receipts CASCADE;
