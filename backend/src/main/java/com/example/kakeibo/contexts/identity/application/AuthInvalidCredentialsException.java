package com.example.kakeibo.contexts.identity.application;

public class AuthInvalidCredentialsException extends RuntimeException {

    public AuthInvalidCredentialsException() {
        super("Authentication failed");
    }
}
