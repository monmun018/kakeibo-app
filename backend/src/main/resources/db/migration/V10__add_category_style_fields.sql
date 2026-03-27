ALTER TABLE categories
    ADD COLUMN IF NOT EXISTS icon VARCHAR(64),
    ADD COLUMN IF NOT EXISTS color VARCHAR(32);

UPDATE categories
SET icon = COALESCE(icon, 'dots'),
    color = COALESCE(color, '#9ca3af')
WHERE icon IS NULL
   OR color IS NULL;
