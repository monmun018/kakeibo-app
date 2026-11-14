package kakeibo.contexts.imports.statement.application;

/** Signals that the selected statement commit must abort because a duplicate exists. */
public class ImportConflictException extends RuntimeException {
    /** Creates the stable duplicate-conflict error exposed by Statement Import. */
    public ImportConflictException(String message) {
        super(message);
    }
}
