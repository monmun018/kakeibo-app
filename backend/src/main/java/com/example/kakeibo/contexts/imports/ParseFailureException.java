package com.example.kakeibo.contexts.imports;

public class ParseFailureException extends RuntimeException {
    public ParseFailureException(String message, Throwable cause) {
        super(message, cause);
    }
}
