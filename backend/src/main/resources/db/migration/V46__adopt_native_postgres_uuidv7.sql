-- =============================================================================
-- Migration: V46__adopt_native_postgres_uuidv7.sql
-- Description: Switch all UUID primary key column defaults from legacy
--              uuid_generate_v4() / gen_random_uuid() to PostgreSQL 18 native
--              uuidv7().
-- =============================================================================

-- Adopt PostgreSQL 18 native uuidv7() default across all entity primary keys
ALTER TABLE account_deletion_operations ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE account_source_cleanups ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE accounts ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE auth_security_events ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE bank_import_rules ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE budgets ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE categories ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE csv_import_sessions ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE export_jobs ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE mail_import_candidates ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE mail_import_connections ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE mail_import_messages ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE mail_import_run_items ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE mail_import_runs ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE mail_import_verification_sessions ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE monthly_category_snapshots ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE monthly_currency_snapshots ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE notifications ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE outbox_events ALTER COLUMN event_id SET DEFAULT uuidv7();
ALTER TABLE password_reset_tokens ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_assets ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_commands ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_draft_items ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_draft_revisions ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_drafts ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_events ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_evidence ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_extractions ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_pages ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_runs ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipt_upload_intents ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE receipts ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE refresh_rotation_requests ALTER COLUMN request_id SET DEFAULT uuidv7();
ALTER TABLE refresh_token_families ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE refresh_tokens ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE restore_sessions ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE transaction_commands ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE transaction_import_sessions ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE transaction_source_metadata ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE transactions ALTER COLUMN id SET DEFAULT uuidv7();
ALTER TABLE users ALTER COLUMN id SET DEFAULT uuidv7();
