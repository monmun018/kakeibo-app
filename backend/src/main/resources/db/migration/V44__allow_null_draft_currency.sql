-- Allow null currency in receipt drafts when OCR cannot detect currency
ALTER TABLE receipt_drafts ALTER COLUMN currency DROP NOT NULL;
ALTER TABLE receipt_drafts ALTER COLUMN currency DROP DEFAULT;
