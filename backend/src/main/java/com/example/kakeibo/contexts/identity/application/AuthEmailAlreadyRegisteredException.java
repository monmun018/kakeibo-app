package com.example.kakeibo.contexts.identity.application;

public class AuthEmailAlreadyRegisteredException extends RuntimeException {

    public AuthEmailAlreadyRegisteredException() {
        super("Email already registered");
    }
}
