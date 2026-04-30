ALTER TABLE receipt_sessions
    DROP CONSTRAINT IF EXISTS chk_receipt_sessions_stage;

ALTER TABLE receipt_sessions
    ADD CONSTRAINT chk_receipt_sessions_stage
        CHECK (
            processing_stage IS NULL OR
            processing_stage IN (
                'FILE_ACCEPTED',
                'QUEUED',
                'NORMALIZING',
                'OCR_RUNNING',
                'OCR_REQUESTING',
                'OCR_RESPONSE_RECEIVED',
                'OCR_RESPONSE_PARSING',
                'OCR_DONE',
                'AI_PARSING',
                'AI_DONE',
                'LLM_REQUESTING',
                'LLM_RESPONSE_RECEIVED',
                'LLM_RESPONSE_PARSING',
                'LLM_DONE',
                'DRAFT_SAVING',
                'DRAFT_READY',
                'SUCCEEDED',
                'FAILED',
                'ERROR'
            )
        );

ALTER TABLE receipt_processing_jobs
    DROP CONSTRAINT IF EXISTS chk_receipt_processing_jobs_stage;

ALTER TABLE receipt_processing_jobs
    ADD CONSTRAINT chk_receipt_processing_jobs_stage
        CHECK (
            stage IN (
                'FILE_ACCEPTED',
                'QUEUED',
                'NORMALIZING',
                'OCR_RUNNING',
                'OCR_REQUESTING',
                'OCR_RESPONSE_RECEIVED',
                'OCR_RESPONSE_PARSING',
                'OCR_DONE',
                'AI_PARSING',
                'AI_DONE',
                'LLM_REQUESTING',
                'LLM_RESPONSE_RECEIVED',
                'LLM_RESPONSE_PARSING',
                'LLM_DONE',
                'DRAFT_SAVING',
                'DRAFT_READY',
                'SUCCEEDED',
                'FAILED',
                'ERROR'
            )
        );
