package kakeibo.contexts.dataportability.csv.application;

import java.util.Map;

/** Application exception mapped to HTTP 422 when an uploaded CSV fails preset recognition or parsing. */
public class CsvPresetException extends RuntimeException {

    private final String errorCode;
    private final Map<String, Object> details;

    /** Creates a preset recognition/parsing failure with a stable API error code and details. */
    public CsvPresetException(String errorCode, String message, Map<String, Object> details) {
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

    /** Creates an exception for malformed CSV structure or unreadable UTF-8 bytes. */
    public static CsvPresetException malformedFile(String message) {
        return new CsvPresetException("CSV_MALFORMED_FILE", message, Map.of());
    }
}
