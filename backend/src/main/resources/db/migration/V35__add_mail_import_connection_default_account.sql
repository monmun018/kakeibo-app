ALTER TABLE mail_import_connections
    ADD COLUMN default_account_id UUID REFERENCES accounts(id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS ix_mail_import_connection_default_account
    ON mail_import_connections(default_account_id)
    WHERE default_account_id IS NOT NULL;
