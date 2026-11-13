package kakeibo.sharedkernel.application;

/** Application exception mapped to HTTP 409 when a business state conflict prevents an operation. */
public class ConflictException extends RuntimeException {
    public ConflictException(String message) {
        super(message);
    }
}
