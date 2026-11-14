package kakeibo.contexts.receipt.application;

import kakeibo.sharedkernel.application.UnprocessableException;
import lombok.Getter;

/** Carries a stable processing stage and error code across the application/API boundary. */
@Getter
public class ReceiptProcessingException extends UnprocessableException {

    private final String stage;
    private final String errorCode;

    /**
     * Creates a client-visible processing failure with machine-readable workflow context.
     *
     * @param message safe human-readable failure detail
     * @param stage stage at which processing stopped
     * @param errorCode stable error code used by clients and metrics
     */
    public ReceiptProcessingException(String message, String stage, String errorCode) {
        super(message);
        this.stage = stage;
        this.errorCode = errorCode;
    }
}
