package com.example.kakeibo.api.error;

public class FeatureTemporarilyDisabledException extends RuntimeException {

    public FeatureTemporarilyDisabledException(String message) {
        super(message);
    }
}
