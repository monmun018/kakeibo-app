package com.example.kakeibo.api.contract;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.kakeibo.api.controller.GlobalExceptionHandler;
import com.example.kakeibo.api.error.ApiErrorResponse;
import com.example.kakeibo.api.error.ConflictException;
import com.example.kakeibo.api.error.ImportConflictException;
import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.api.error.UnprocessableException;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class GlobalErrorContractTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/test");

    @Test
    void not_found_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response = handler.handleNotFound(new NotFoundException("missing"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("NOT_FOUND");
    }

    @Test
    void conflict_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response = handler.handleConflict(new ConflictException("conflict"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("CONFLICT");
    }

    @Test
    void import_conflict_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response = handler.handleImportConflict(new ImportConflictException("duplicate"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("IMPORT_CONFLICT");
    }

    @Test
    void unprocessable_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response = handler.handleUnprocessable(new UnprocessableException("invalid"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("UNPROCESSABLE");
    }
}
