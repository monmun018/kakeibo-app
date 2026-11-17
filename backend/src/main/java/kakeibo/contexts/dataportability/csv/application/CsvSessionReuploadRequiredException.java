package kakeibo.contexts.dataportability.csv.application;

import kakeibo.sharedkernel.application.ConflictException;

/**
 * Raised when a client tries to configure or commit a legacy pending CSV session created before
 * preset-based imports.
 */
public class CsvSessionReuploadRequiredException extends ConflictException {

    private static final String ERROR_CODE = "CSV_SESSION_REUPLOAD_REQUIRED";

    /** Creates the re-upload required conflict exception. */
    public CsvSessionReuploadRequiredException(String message) {
        super(message);
    }

    public String errorCode() {
        return ERROR_CODE;
    }
}
