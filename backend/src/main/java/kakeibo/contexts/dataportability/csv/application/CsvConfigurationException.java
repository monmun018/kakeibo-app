package kakeibo.contexts.dataportability.csv.application;

import java.util.Map;

/**
 * Application exception mapped to HTTP 400 when preset session configuration references missing,
 * invalid, ambiguous, or currency-mismatched accounts/categories.
 */
public class CsvConfigurationException extends RuntimeException {

    private final String errorCode;
    private final Map<String, Object> details;

    /** Creates a configuration failure with structured field/reference details for the UI. */
    public CsvConfigurationException(String errorCode, String message, Map<String, Object> details) {
        super(message);
        this.errorCode = errorCode;
        this.details = details == null ? Map.of() : details;
    }

    public String errorCode() {
        return errorCode;
    }

    public Map<String, Object> details() {
        return details;
    }
}
