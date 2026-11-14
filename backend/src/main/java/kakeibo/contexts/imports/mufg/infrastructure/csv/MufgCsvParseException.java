package kakeibo.contexts.imports.mufg.infrastructure.csv;

/** Indicates a failure during MUFG CSV header or row validation. */
public class MufgCsvParseException extends RuntimeException {
    private final String errorCode;
    private final Integer rowNumber;

    public MufgCsvParseException(String errorCode, String message) {
        this(errorCode, message, null, null);
    }

    public MufgCsvParseException(String errorCode, String message, Integer rowNumber) {
        this(errorCode, message, rowNumber, null);
    }

    public MufgCsvParseException(
            String errorCode, String message, Integer rowNumber, Throwable cause) {
        super(errorCode + ": " + message, cause);
        this.errorCode = errorCode;
        this.rowNumber = rowNumber;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public Integer getRowNumber() {
        return rowNumber;
    }
}
