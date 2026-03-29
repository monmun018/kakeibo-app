package com.example.kakeibo.contexts.receipt.infrastructure;

import com.example.kakeibo.api.error.UnprocessableException;
import lombok.Getter;

@Getter
public class ReceiptProcessingException extends UnprocessableException {

    private final String stage;
    private final String errorCode;

    public ReceiptProcessingException(String message, String stage, String errorCode) {
        super(message);
        this.stage = stage;
        this.errorCode = errorCode;
    }
}
