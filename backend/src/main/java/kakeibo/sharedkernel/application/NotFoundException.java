package kakeibo.sharedkernel.application;

/** Application exception mapped to HTTP 404 when a requested resource does not exist or is inaccessible. */
public class NotFoundException extends RuntimeException {
    public NotFoundException(String message) {
        super(message);
    }
}
