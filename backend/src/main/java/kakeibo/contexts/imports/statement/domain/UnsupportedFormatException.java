package kakeibo.contexts.imports.statement.domain;

/** Signals a valid PDF whose layout, limits, or selected profile cannot be imported. */
public class UnsupportedFormatException extends RuntimeException {
    /** Creates the stable unsupported-statement failure exposed through the API error contract. */
    public UnsupportedFormatException(String message) {
        super(message);
    }
}
