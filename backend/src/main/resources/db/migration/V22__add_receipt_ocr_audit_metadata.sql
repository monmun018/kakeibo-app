ALTER TABLE receipt_sessions
    ADD COLUMN ocr_provider VARCHAR(80),
    ADD COLUMN ocr_engine VARCHAR(120),
    ADD COLUMN parser_provider VARCHAR(80),
    ADD COLUMN parser_model VARCHAR(120),
    ADD COLUMN parser_prompt_version VARCHAR(40);

ALTER TABLE receipt_processing_jobs
    ADD COLUMN ocr_provider VARCHAR(80),
    ADD COLUMN ocr_engine VARCHAR(120),
    ADD COLUMN parser_provider VARCHAR(80),
    ADD COLUMN parser_model VARCHAR(120),
    ADD COLUMN parser_prompt_version VARCHAR(40);

ALTER TABLE receipt_drafts
    ADD COLUMN ocr_provider VARCHAR(80),
    ADD COLUMN ocr_engine VARCHAR(120),
    ADD COLUMN parser_provider VARCHAR(80),
    ADD COLUMN parser_model VARCHAR(120),
    ADD COLUMN parser_prompt_version VARCHAR(40);
