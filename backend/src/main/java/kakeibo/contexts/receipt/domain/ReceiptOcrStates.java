package kakeibo.contexts.receipt.domain;

/** Defines the stable receipt, job, draft, confirmation and error states shared by the context. */
public final class ReceiptOcrStates {

    private ReceiptOcrStates() {}

    public static final String STATUS_AWAITING_UPLOAD = "AWAITING_UPLOAD";
    public static final String STATUS_PROCESSING = "PROCESSING";
    public static final String STATUS_READY_FOR_REVIEW = "READY_FOR_REVIEW";
    public static final String STATUS_CONFIRMED = "CONFIRMED";
    public static final String STATUS_FAILED = "FAILED";

    public static final String STAGE_FILE_ACCEPTED = "FILE_ACCEPTED";
    public static final String STAGE_QUEUED = "QUEUED";
    public static final String STAGE_NORMALIZING = "NORMALIZING";
    public static final String STAGE_OCR_RUNNING = "OCR_RUNNING";
    public static final String STAGE_OCR_DONE = "OCR_DONE";
    public static final String STAGE_AI_PARSING = "AI_PARSING";
    public static final String STAGE_AI_DONE = "AI_DONE";
    public static final String STAGE_DRAFT_SAVING = "DRAFT_SAVING";
    public static final String STAGE_DRAFT_READY = "DRAFT_READY";
    public static final String STAGE_ERROR = "ERROR";

    public static final String JOB_QUEUED = "QUEUED";
    public static final String JOB_RUNNING = "RUNNING";
    public static final String JOB_SUCCEEDED = "SUCCEEDED";
    public static final String JOB_FAILED = "FAILED";

    public static final String DRAFT_ACTIVE = "ACTIVE";
    public static final String DRAFT_CONFIRMED = "CONFIRMED";

    public static final String CONFIRM_STARTED = "STARTED";
    public static final String CONFIRM_SUCCEEDED = "SUCCEEDED";
    public static final String CONFIRM_FAILED = "FAILED";

    public static final String ERROR_INVALID_FILE_TYPE = "INVALID_FILE_TYPE";
    public static final String ERROR_FILE_TOO_LARGE = "FILE_TOO_LARGE";
    public static final String ERROR_EMPTY_FILE = "EMPTY_FILE";
    public static final String ERROR_FILE_METADATA_MISMATCH = "FILE_METADATA_MISMATCH";
    public static final String ERROR_INVALID_RECEIPT_STATE = "INVALID_RECEIPT_STATE";
    public static final String ERROR_UPLOAD_SESSION_EXPIRED = "UPLOAD_SESSION_EXPIRED";
    public static final String ERROR_DRAFT_NOT_READY = "DRAFT_NOT_READY";
    public static final String ERROR_DRAFT_VERSION_CONFLICT = "DRAFT_VERSION_CONFLICT";
    public static final String ERROR_IDEMPOTENCY_KEY_REQUIRED = "IDEMPOTENCY_KEY_REQUIRED";
    public static final String ERROR_IDEMPOTENCY_KEY_CONFLICT = "IDEMPOTENCY_KEY_CONFLICT";
    public static final String ERROR_RETRY_NOT_ALLOWED = "RETRY_NOT_ALLOWED";
    public static final String ERROR_PREVIEW_ACCESS_DENIED = "PREVIEW_ACCESS_DENIED";
    public static final String ERROR_AWAITING_UPLOAD_TIMEOUT = "AWAITING_UPLOAD_TIMEOUT";
    public static final String ERROR_QUEUED_TIMEOUT = "QUEUED_TIMEOUT";
    public static final String ERROR_OCR_REQUEST_FAILED = "OCR_REQUEST_FAILED";
    public static final String ERROR_OCR_RESPONSE_PARSE_FAILED = "OCR_RESPONSE_PARSE_FAILED";
    public static final String ERROR_AI_REQUEST_FAILED = "AI_REQUEST_FAILED";
    public static final String ERROR_AI_RESPONSE_PARSE_FAILED = "AI_RESPONSE_PARSE_FAILED";
    public static final String ERROR_DRAFT_SAVE_FAILED = "DRAFT_SAVE_FAILED";
    public static final String ERROR_PROCESSING_TIMEOUT = "PROCESSING_TIMEOUT";
    public static final String ERROR_UNEXPECTED_PROCESSING_FAILURE = "UNEXPECTED_PROCESSING_FAILURE";
}
