package com.example.kakeibo.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.kakeibo.api.controller.GlobalExceptionHandler;
import com.example.kakeibo.api.error.ApiErrorResponse;
import com.example.kakeibo.contexts.identity.application.AuthFailureException;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class AuthFailureContractTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest("POST", "/internal/bff/auth/login");

    @Test
    void duplicate_email_is_an_actionable_conflict() {
        ResponseEntity<ApiErrorResponse> response = handler.handleAuthFailure(
                AuthFailureException.emailAlreadyRegistered(), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("AUTH_EMAIL_ALREADY_REGISTERED");
    }

    @Test
    void invalid_credentials_do_not_identify_the_failed_credential() {
        ResponseEntity<ApiErrorResponse> response = handler.handleAuthFailure(
                AuthFailureException.invalidCredentials(), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("AUTH_INVALID_CREDENTIALS");
        assertThat(response.getBody().error().message()).isEqualTo("Authentication failed");
    }

    @Test
    void rate_limit_exposes_only_the_recovery_wait() {
        ResponseEntity<ApiErrorResponse> response = handler.handleAuthFailure(
                AuthFailureException.rateLimited(125), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(response.getHeaders().getFirst("Retry-After")).isEqualTo("125");
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("AUTH_RATE_LIMITED");
        assertThat(response.getBody().error().details()).isEqualTo(Map.of("retryAfterSeconds", 125L));
    }
}
