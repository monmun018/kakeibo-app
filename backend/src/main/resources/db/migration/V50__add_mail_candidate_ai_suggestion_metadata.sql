ALTER TABLE mail_import_candidates
    ADD COLUMN category_suggestion_source VARCHAR(32),
    ADD COLUMN category_suggestion_confidence DOUBLE PRECISION;
