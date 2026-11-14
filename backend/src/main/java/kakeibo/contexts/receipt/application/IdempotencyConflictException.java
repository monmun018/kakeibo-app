package kakeibo.contexts.receipt.application;

/**
 * Signals that a client reused an idempotency key with a different request payload or against a
 * different receipt aggregate.
 */
public class IdempotencyConflictException extends RuntimeException {

    /** Creates an idempotency conflict exception with the given diagnostic message. */
    public IdempotencyConflictException(String message) {
        super(message);
    }
}
