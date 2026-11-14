package kakeibo.contexts.imports.statement.domain;

/** Wraps unexpected PDF extraction failures without exposing parser implementation details. */
public class ParseFailureException extends RuntimeException {
    /** Creates a parse failure while retaining its diagnostic cause. */
    public ParseFailureException(String message, Throwable cause) {
        super(message, cause);
    }
}
