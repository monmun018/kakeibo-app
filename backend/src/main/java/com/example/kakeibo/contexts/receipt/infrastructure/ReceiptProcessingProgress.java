package com.example.kakeibo.contexts.receipt.infrastructure;

public final class ReceiptProcessingProgress {

    public static final String STAGE_QUEUED = "QUEUED";
    public static final String STAGE_OCR_REQUESTING = "OCR_REQUESTING";
    public static final String STAGE_OCR_RESPONSE_RECEIVED = "OCR_RESPONSE_RECEIVED";
    public static final String STAGE_OCR_RESPONSE_PARSING = "OCR_RESPONSE_PARSING";
    public static final String STAGE_OCR_DONE = "OCR_DONE";
    public static final String STAGE_LLM_REQUESTING = "LLM_REQUESTING";
    public static final String STAGE_LLM_RESPONSE_RECEIVED = "LLM_RESPONSE_RECEIVED";
    public static final String STAGE_LLM_RESPONSE_PARSING = "LLM_RESPONSE_PARSING";
    public static final String STAGE_LLM_DONE = "LLM_DONE";
    public static final String STAGE_DRAFT_SAVING = "DRAFT_SAVING";
    public static final String STAGE_SUCCEEDED = "SUCCEEDED";
    public static final String STAGE_FAILED = "FAILED";

    public static final String ERROR_OCR_REQUEST_FAILED = "OCR_REQUEST_FAILED";
    public static final String ERROR_OCR_RESPONSE_PARSE_FAILED = "OCR_RESPONSE_PARSE_FAILED";
    public static final String ERROR_LLM_REQUEST_FAILED = "LLM_REQUEST_FAILED";
    public static final String ERROR_LLM_RESPONSE_PARSE_FAILED = "LLM_RESPONSE_PARSE_FAILED";
    public static final String ERROR_DRAFT_SAVE_FAILED = "DRAFT_SAVE_FAILED";
    public static final String ERROR_PROCESSING_FAILED = "PROCESSING_FAILED";

    private ReceiptProcessingProgress() {}

    public static String stageLabel(String stage) {
        if (stage == null || stage.isBlank()) {
            return null;
        }
        return switch (stage) {
            case STAGE_QUEUED -> "Queued";
            case STAGE_OCR_REQUESTING -> "Uploading to OCR";
            case STAGE_OCR_RESPONSE_RECEIVED -> "OCR response received";
            case STAGE_OCR_RESPONSE_PARSING -> "Parsing OCR response";
            case STAGE_OCR_DONE -> "OCR complete";
            case STAGE_LLM_REQUESTING -> "Calling Gemini";
            case STAGE_LLM_RESPONSE_RECEIVED -> "Gemini response received";
            case STAGE_LLM_RESPONSE_PARSING -> "Parsing Gemini response";
            case STAGE_LLM_DONE -> "Gemini parsing complete";
            case STAGE_DRAFT_SAVING -> "Saving draft";
            case STAGE_SUCCEEDED -> "Completed";
            case STAGE_FAILED -> "Failed";
            default -> stage;
        };
    }
}
