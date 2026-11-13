package kakeibo.sharedkernel.application;

/** Application exception mapped to HTTP 422 when input is syntactically valid but fails domain rules. */
public class UnprocessableException extends RuntimeException {
    public UnprocessableException(String message) {
        super(message);
    }
}
