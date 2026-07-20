package com.example.kakeibo.contexts.identity.application;

public class AuthGoogleFailedException extends RuntimeException {

    public AuthGoogleFailedException() {
        super("Google authentication failed");
    }
}
