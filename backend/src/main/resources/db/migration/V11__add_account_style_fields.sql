ALTER TABLE accounts
    ADD COLUMN IF NOT EXISTS icon VARCHAR(64),
    ADD COLUMN IF NOT EXISTS color VARCHAR(32);

UPDATE accounts
SET icon = COALESCE(icon, 'wallet'),
    color = COALESCE(color, '#0ea5e9')
WHERE icon IS NULL
   OR color IS NULL;
