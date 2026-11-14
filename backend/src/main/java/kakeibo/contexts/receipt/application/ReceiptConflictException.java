package kakeibo.contexts.receipt.application;

/**
 * Signals that a receipt mutation conflicted with the current receipt state, optimistic draft
 * version, or an in-flight concurrent command.
 */
public class ReceiptConflictException extends RuntimeException {

    /** Creates a conflict exception with the given diagnostic message. */
    public ReceiptConflictException(String message) {
        super(message);
    }

    /** Creates a conflict exception with the given diagnostic message and underlying cause. */
    public ReceiptConflictException(String message, Throwable cause) {
        super(message, cause);
    }
}
