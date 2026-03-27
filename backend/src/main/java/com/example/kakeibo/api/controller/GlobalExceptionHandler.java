package com.example.kakeibo.api.controller;

import com.example.kakeibo.api.error.ApiErrorResponse;
import com.example.kakeibo.api.error.ConflictException;
import com.example.kakeibo.api.error.FeatureTemporarilyDisabledException;
import com.example.kakeibo.api.error.ImportConflictException;
import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.api.error.UnprocessableException;
import com.example.kakeibo.contexts.imports.EncryptedPdfException;
import com.example.kakeibo.contexts.imports.ParseFailureException;
import com.example.kakeibo.contexts.imports.UnsupportedFormatException;
import java.util.HashMap;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(NotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(ApiErrorResponse.of("NOT_FOUND", ex.getMessage()));
    }

    @ExceptionHandler(ImportConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleImportConflict(ImportConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiErrorResponse.of("IMPORT_CONFLICT", ex.getMessage()));
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleConflict(ConflictException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(ApiErrorResponse.of("CONFLICT", ex.getMessage()));
    }

    @ExceptionHandler(FeatureTemporarilyDisabledException.class)
    public ResponseEntity<ApiErrorResponse> handleFeatureDisabled(FeatureTemporarilyDisabledException ex) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiErrorResponse.of("FEATURE_TEMP_DISABLED", ex.getMessage()));
    }

    @ExceptionHandler({UnsupportedFormatException.class, EncryptedPdfException.class})
    public ResponseEntity<ApiErrorResponse> handleUnsupported(RuntimeException ex) {
        return ResponseEntity.unprocessableEntity().body(ApiErrorResponse.of("UNSUPPORTED_FORMAT", ex.getMessage()));
    }

    @ExceptionHandler(UnprocessableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnprocessable(UnprocessableException ex) {
        return ResponseEntity.unprocessableEntity().body(ApiErrorResponse.of("UNPROCESSABLE", ex.getMessage()));
    }

    @ExceptionHandler(ParseFailureException.class)
    public ResponseEntity<ApiErrorResponse> handleParseFailure(ParseFailureException ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiErrorResponse.of("PARSE_FAILURE", "Failed to parse PDF"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(MethodArgumentNotValidException ex) {
        Map<String, String> errors = new HashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.put(fieldError.getField(), fieldError.getDefaultMessage());
        }
        Map<String, Object> details = new HashMap<>();
        details.put("fields", errors);
        return ResponseEntity.badRequest().body(ApiErrorResponse.of("VALIDATION_ERROR", "Validation failed", details));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleBadRequest(IllegalArgumentException ex) {
        return ResponseEntity.badRequest().body(ApiErrorResponse.of("BAD_REQUEST", ex.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleGeneric(Exception ex) {
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiErrorResponse.of("INTERNAL_ERROR", "Internal server error"));
    }
}
