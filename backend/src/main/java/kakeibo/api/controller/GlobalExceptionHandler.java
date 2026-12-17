package kakeibo.api.controller;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.HashMap;
import java.util.Map;
import kakeibo.api.error.ApiErrorResponse;
import kakeibo.api.error.FeatureTemporarilyDisabledException;
import kakeibo.contexts.dataportability.backup.application.RestoreInvalidArchiveException;
import kakeibo.contexts.dataportability.backup.application.RestoreTargetConflictException;
import kakeibo.contexts.dataportability.csv.application.CsvConfigurationException;
import kakeibo.contexts.dataportability.csv.application.CsvPresetException;
import kakeibo.contexts.dataportability.csv.application.CsvSessionReuploadRequiredException;
import kakeibo.contexts.identity.auth.application.AuthEmailAlreadyRegisteredException;
import kakeibo.contexts.identity.auth.application.AuthGoogleFailedException;
import kakeibo.contexts.identity.auth.application.AuthInvalidCredentialsException;
import kakeibo.contexts.identity.auth.application.AuthRateLimitedException;
import kakeibo.contexts.identity.auth.application.RefreshGrantException;
import kakeibo.contexts.identity.reauth.application.InvalidReauthCredentialException;
import kakeibo.contexts.identity.reauth.application.ReauthMethodNotAllowedException;
import kakeibo.contexts.imports.mail.application.MailImportAccountCurrencyMismatchException;
import kakeibo.contexts.imports.mail.application.MailImportAiUnavailableException;
import kakeibo.contexts.imports.mail.application.MailImportCandidateNotReviewableException;
import kakeibo.contexts.imports.mail.application.MailImportCandidateVersionConflictException;
import kakeibo.contexts.imports.mail.application.MailImportConnectionNotReadyException;
import kakeibo.contexts.imports.mail.application.MailImportFeatureDisabledException;
import kakeibo.contexts.imports.mail.application.MailImportInvalidCandidateReviewException;
import kakeibo.contexts.imports.mail.application.MailImportVerificationExpiredException;
import kakeibo.contexts.imports.mail.application.MailImportVerificationNotFoundException;
import kakeibo.contexts.imports.statement.application.ImportConflictException;
import kakeibo.contexts.imports.statement.domain.EncryptedPdfException;
import kakeibo.contexts.imports.statement.domain.ParseFailureException;
import kakeibo.contexts.imports.statement.domain.UnsupportedFormatException;
import kakeibo.contexts.ledger.account.application.AccountArchivedException;
import kakeibo.contexts.ledger.account.application.AccountHasTransactionsException;
import kakeibo.contexts.ledger.account.domain.AccountCurrencyCannotChangeException;
import kakeibo.contexts.ledger.category.application.CategoryHasTransactionsException;
import kakeibo.platform.mail.EmailDeliveryUnavailableException;
import kakeibo.platform.observability.RequestCorrelationFilter;
import kakeibo.platform.security.ReauthRequiredException;
import kakeibo.platform.security.ReauthTokenFamilyRequiredException;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.application.UnprocessableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.async.AsyncRequestTimeoutException;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import org.springframework.web.util.DisconnectedClientHelper;

/** Maps application failures to API responses and handles normal async connection termination. */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(AuthEmailAlreadyRegisteredException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthEmailAlreadyRegistered(
            AuthEmailAlreadyRegisteredException ex, HttpServletRequest request) {
        logAuthFailure(request, HttpStatus.CONFLICT, "AUTH_EMAIL_ALREADY_REGISTERED", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of("AUTH_EMAIL_ALREADY_REGISTERED", "Email already registered"));
    }

    @ExceptionHandler(AuthInvalidCredentialsException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthInvalidCredentials(
            AuthInvalidCredentialsException ex, HttpServletRequest request) {
        logAuthFailure(request, HttpStatus.UNAUTHORIZED, "AUTH_INVALID_CREDENTIALS", ex);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiErrorResponse.of("AUTH_INVALID_CREDENTIALS", "Authentication failed"));
    }

    @ExceptionHandler(AuthRateLimitedException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthRateLimited(
            AuthRateLimitedException ex, HttpServletRequest request) {
        logAuthFailure(request, HttpStatus.TOO_MANY_REQUESTS, "AUTH_RATE_LIMITED", ex);
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(ex.retryAfterSeconds()))
                .body(
                        ApiErrorResponse.of(
                                "AUTH_RATE_LIMITED",
                                "Too many authentication attempts",
                                Map.of("retryAfterSeconds", ex.retryAfterSeconds())));
    }

    @ExceptionHandler(AuthGoogleFailedException.class)
    public ResponseEntity<ApiErrorResponse> handleAuthGoogleFailed(
            AuthGoogleFailedException ex, HttpServletRequest request) {
        logAuthFailure(request, HttpStatus.UNAUTHORIZED, "AUTH_GOOGLE_FAILED", ex);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiErrorResponse.of("AUTH_GOOGLE_FAILED", "Google authentication failed"));
    }

    @ExceptionHandler(ReauthRequiredException.class)
    public ResponseEntity<ApiErrorResponse> handleReauthRequired(
            ReauthRequiredException ex, HttpServletRequest request) {
        logAuthFailure(request, HttpStatus.FORBIDDEN, "REAUTH_REQUIRED", ex);
        Map<String, Object> details = new HashMap<>();
        details.put("action", ex.action().name());
        details.put("target", ex.target());
        details.put("allowedMethods", ex.allowedMethods());
        details.put("emailHint", ex.emailHint());
        details.put("reason", ex.reason());
        return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(ApiErrorResponse.of("REAUTH_REQUIRED", ex.getMessage(), details));
    }

    @ExceptionHandler(ReauthTokenFamilyRequiredException.class)
    public ResponseEntity<ApiErrorResponse> handleReauthTokenFamilyRequired(
            ReauthTokenFamilyRequiredException ex, HttpServletRequest request) {
        logAuthFailure(request, HttpStatus.UNAUTHORIZED, "TOKEN_FAMILY_REQUIRED", ex);
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ApiErrorResponse.of("TOKEN_FAMILY_REQUIRED", ex.getMessage()));
    }

    @ExceptionHandler(InvalidReauthCredentialException.class)
    public ResponseEntity<ApiErrorResponse> handleInvalidReauthCredential(
            InvalidReauthCredentialException ex, HttpServletRequest request) {
        logAuthFailure(request, HttpStatus.BAD_REQUEST, ex.errorCode(), ex);
        return ResponseEntity.badRequest()
                .body(ApiErrorResponse.of(ex.errorCode(), ex.getMessage()));
    }

    @ExceptionHandler(ReauthMethodNotAllowedException.class)
    public ResponseEntity<ApiErrorResponse> handleReauthMethodNotAllowed(
            ReauthMethodNotAllowedException ex, HttpServletRequest request) {
        logAuthFailure(request, HttpStatus.BAD_REQUEST, "REAUTH_METHOD_NOT_ALLOWED", ex);
        return ResponseEntity.badRequest()
                .body(ApiErrorResponse.of("REAUTH_METHOD_NOT_ALLOWED", ex.getMessage()));
    }

    @ExceptionHandler(EmailDeliveryUnavailableException.class)
    public ResponseEntity<ApiErrorResponse> handleEmailDeliveryUnavailable(
            EmailDeliveryUnavailableException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.SERVICE_UNAVAILABLE, "EMAIL_DELIVERY_UNAVAILABLE", ex);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiErrorResponse.of("EMAIL_DELIVERY_UNAVAILABLE", ex.getMessage()));
    }

    public ResponseEntity<ApiErrorResponse> handleNotFound(NotFoundException ex) {
        return handleNotFound(ex, null);
    }

    @ExceptionHandler(NotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleNotFound(
            NotFoundException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.NOT_FOUND, "NOT_FOUND", ex);
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(ApiErrorResponse.of("NOT_FOUND", ex.getMessage()));
    }

    public ResponseEntity<ApiErrorResponse> handleImportConflict(ImportConflictException ex) {
        return handleImportConflict(ex, null);
    }

    @ExceptionHandler(ImportConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleImportConflict(
            ImportConflictException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.CONFLICT, "IMPORT_CONFLICT", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of("IMPORT_CONFLICT", ex.getMessage()));
    }

    /**
     * Maps the account deletion invariant to a stable client-facing conflict contract.
     *
     * @param ex domain failure raised when active transactions reference the account
     * @param request current request used for correlation-aware logging
     * @return a conflict response identified by {@code ACCOUNT_HAS_TRANSACTIONS}
     */
    @ExceptionHandler(AccountHasTransactionsException.class)
    public ResponseEntity<ApiErrorResponse> handleAccountHasTransactions(
            AccountHasTransactionsException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.CONFLICT, "ACCOUNT_HAS_TRANSACTIONS", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of("ACCOUNT_HAS_TRANSACTIONS", ex.getMessage()));
    }

    /**
     * Maps an archived account mutation failure to a stable client-facing conflict contract.
     *
     * @param ex domain failure raised when write operations target an archived account
     * @param request current request used for correlation-aware logging
     * @return a conflict response identified by {@code ACCOUNT_ARCHIVED}
     */
    @ExceptionHandler(AccountArchivedException.class)
    public ResponseEntity<ApiErrorResponse> handleAccountArchived(
            AccountArchivedException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.CONFLICT, "ACCOUNT_ARCHIVED", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of("ACCOUNT_ARCHIVED", ex.getMessage()));
    }

    /**
     * Maps the category deletion invariant to a stable client-facing conflict contract.
     *
     * @param ex domain failure raised when active transactions reference the category
     * @param request current request used for correlation-aware logging
     * @return a conflict response identified by {@code CATEGORY_HAS_TRANSACTIONS}
     */
    @ExceptionHandler(CategoryHasTransactionsException.class)
    public ResponseEntity<ApiErrorResponse> handleCategoryHasTransactions(
            CategoryHasTransactionsException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.CONFLICT, "CATEGORY_HAS_TRANSACTIONS", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of("CATEGORY_HAS_TRANSACTIONS", ex.getMessage()));
    }

    /**
     * Maps the account currency immutability invariant to a stable client-facing conflict contract.
     *
     * @param ex domain failure raised when attempting to change currency for an account with
     *     transactions
     * @param request current request used for correlation-aware logging
     * @return a conflict response identified by {@code ACCOUNT_CURRENCY_CANNOT_CHANGE}
     */
    @ExceptionHandler(AccountCurrencyCannotChangeException.class)
    public ResponseEntity<ApiErrorResponse> handleAccountCurrencyCannotChange(
            AccountCurrencyCannotChangeException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.CONFLICT, "ACCOUNT_CURRENCY_CANNOT_CHANGE", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of("ACCOUNT_CURRENCY_CANNOT_CHANGE", ex.getMessage()));
    }

    /**
     * Maps unhandled database integrity constraint violations to a stable client-facing conflict
     * contract.
     *
     * @param ex data integrity violation raised by foreign key or unique constraint failures
     * @param request current request used for correlation-aware logging
     * @return a conflict response identified by {@code DATA_CONFLICT}
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ApiErrorResponse> handleDataIntegrityViolation(
            DataIntegrityViolationException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.CONFLICT, "DATA_CONFLICT", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(
                        ApiErrorResponse.of(
                                "DATA_CONFLICT",
                                "Cannot complete operation because the data is still referenced by other records."));
    }

    public ResponseEntity<ApiErrorResponse> handleConflict(ConflictException ex) {
        return handleConflict(ex, null);
    }

    /** A stale ledger write must be retried from freshly loaded account and transaction state. */
    @ExceptionHandler(org.springframework.dao.OptimisticLockingFailureException.class)
    public ResponseEntity<ApiErrorResponse> handleConcurrentLedgerWrite(
            org.springframework.dao.OptimisticLockingFailureException ex, HttpServletRequest request) {
        return handleConflict(
                new ConflictException("Ledger data changed. Reload before retrying."), request);
    }

    @ExceptionHandler(ConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleConflict(
            ConflictException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.CONFLICT, "CONFLICT", ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of("CONFLICT", ex.getMessage()));
    }

    @ExceptionHandler(FeatureTemporarilyDisabledException.class)
    public ResponseEntity<ApiErrorResponse> handleFeatureDisabled(
            FeatureTemporarilyDisabledException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.SERVICE_UNAVAILABLE, "FEATURE_TEMP_DISABLED", ex);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(ApiErrorResponse.of("FEATURE_TEMP_DISABLED", ex.getMessage()));
    }

    @ExceptionHandler(MailImportFeatureDisabledException.class)
    public ResponseEntity<ApiErrorResponse> handleMailImportDisabled(
            MailImportFeatureDisabledException ex, HttpServletRequest request) {
        return handleFeatureDisabled(new FeatureTemporarilyDisabledException(ex.getMessage()), request);
    }

    @ExceptionHandler(MailImportAiUnavailableException.class)
    public ResponseEntity<ApiErrorResponse> handleMailImportAiUnavailable(
            MailImportAiUnavailableException ex, HttpServletRequest request) {
        return stableMailImportError(
                request, HttpStatus.SERVICE_UNAVAILABLE, "MAIL_IMPORT_AI_UNAVAILABLE", ex);
    }

    @ExceptionHandler(MailImportConnectionNotReadyException.class)
    public ResponseEntity<ApiErrorResponse> handleMailImportConnectionNotReady(
            MailImportConnectionNotReadyException ex, HttpServletRequest request) {
        return stableMailImportError(
                request, HttpStatus.CONFLICT, "MAIL_IMPORT_CONNECTION_NOT_READY", ex);
    }

    @ExceptionHandler(MailImportVerificationNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> handleMailImportVerificationNotFound(
            MailImportVerificationNotFoundException ex, HttpServletRequest request) {
        return stableMailImportError(
                request, HttpStatus.NOT_FOUND, "MAIL_IMPORT_VERIFICATION_NOT_FOUND", ex);
    }

    @ExceptionHandler(MailImportVerificationExpiredException.class)
    public ResponseEntity<ApiErrorResponse> handleMailImportVerificationExpired(
            MailImportVerificationExpiredException ex, HttpServletRequest request) {
        return stableMailImportError(request, HttpStatus.GONE, "MAIL_IMPORT_VERIFICATION_EXPIRED", ex);
    }

    @ExceptionHandler(MailImportCandidateVersionConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleMailImportCandidateVersionConflict(
            MailImportCandidateVersionConflictException ex, HttpServletRequest request) {
        return stableMailImportError(
                request, HttpStatus.CONFLICT, "MAIL_IMPORT_CANDIDATE_VERSION_CONFLICT", ex);
    }

    @ExceptionHandler(MailImportCandidateNotReviewableException.class)
    public ResponseEntity<ApiErrorResponse> handleMailImportCandidateNotReviewable(
            MailImportCandidateNotReviewableException ex, HttpServletRequest request) {
        return stableMailImportError(
                request, HttpStatus.CONFLICT, "MAIL_IMPORT_CANDIDATE_NOT_REVIEWABLE", ex);
    }

    @ExceptionHandler(MailImportAccountCurrencyMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleMailImportAccountCurrencyMismatch(
            MailImportAccountCurrencyMismatchException ex, HttpServletRequest request) {
        return stableMailImportError(
                request, HttpStatus.UNPROCESSABLE_CONTENT, "MAIL_IMPORT_ACCOUNT_CURRENCY_MISMATCH", ex);
    }

    @ExceptionHandler(MailImportInvalidCandidateReviewException.class)
    public ResponseEntity<ApiErrorResponse> handleMailImportInvalidCandidateReview(
            MailImportInvalidCandidateReviewException ex, HttpServletRequest request) {
        return stableMailImportError(
                request, HttpStatus.UNPROCESSABLE_CONTENT, "MAIL_IMPORT_INVALID_CANDIDATE_REVIEW", ex);
    }

    @ExceptionHandler({UnsupportedFormatException.class, EncryptedPdfException.class})
    public ResponseEntity<ApiErrorResponse> handleUnsupported(
            RuntimeException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.UNPROCESSABLE_CONTENT, "UNSUPPORTED_FORMAT", ex);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
                .body(ApiErrorResponse.of("UNSUPPORTED_FORMAT", ex.getMessage()));
    }

    public ResponseEntity<ApiErrorResponse> handleUnprocessable(UnprocessableException ex) {
        return handleUnprocessable(ex, null);
    }

    @ExceptionHandler(UnprocessableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnprocessable(
            UnprocessableException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.UNPROCESSABLE_CONTENT, "UNPROCESSABLE", ex);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
                .body(ApiErrorResponse.of("UNPROCESSABLE", ex.getMessage()));
    }

    @ExceptionHandler(ParseFailureException.class)
    public ResponseEntity<ApiErrorResponse> handleParseFailure(
            ParseFailureException ex, HttpServletRequest request) {
        logError(request, HttpStatus.INTERNAL_SERVER_ERROR, "PARSE_FAILURE", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiErrorResponse.of("PARSE_FAILURE", "Failed to parse PDF"));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiErrorResponse> handleValidation(
            MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, Object> errors = new HashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.put(
                    fieldError.getField(),
                    Map.of(
                            "messageKey",
                            validationMessageKey(fieldError.getCode()),
                            "constraint",
                            fieldError.getCode() != null ? fieldError.getCode() : "Invalid"));
        }
        Map<String, Object> details = new HashMap<>();
        details.put("fields", errors);
        log.warn(
                "HTTP validation failed method={} path={} status={} errorCode=VALIDATION_ERROR requestId={} authUserId={} fields={}",
                request.getMethod(),
                request.getRequestURI(),
                HttpStatus.BAD_REQUEST.value(),
                request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID),
                request.getAttribute(RequestCorrelationFilter.ATTR_AUTH_USER_ID),
                errors);
        return ResponseEntity.badRequest()
                .body(ApiErrorResponse.of("VALIDATION_ERROR", "Validation failed", details));
    }

    private String validationMessageKey(String constraint) {
        if (constraint == null) return "apiErrors.validation.invalid";
        return switch (constraint) {
            case "NotBlank", "NotEmpty", "NotNull" -> "apiErrors.validation.required";
            case "Email" -> "apiErrors.validation.email";
            case "Positive", "PositiveOrZero" -> "apiErrors.validation.positive";
            case "Size" -> "apiErrors.validation.size";
            case "Pattern" -> "apiErrors.validation.pattern";
            case "Min", "DecimalMin" -> "apiErrors.validation.min";
            case "Max", "DecimalMax" -> "apiErrors.validation.max";
            default -> "apiErrors.validation.invalid";
        };
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleMessageNotReadable(
            HttpMessageNotReadableException ex, HttpServletRequest request) {
        Throwable cause = ex.getMostSpecificCause();
        String message =
                cause != null && cause.getMessage() != null ? cause.getMessage() : "Malformed JSON request";
        log.warn(
                "HTTP request failed method={} path={} status={} errorCode=BAD_REQUEST requestId={} authUserId={} cause={} message={}",
                request != null ? request.getMethod() : "-",
                request != null ? request.getRequestURI() : "-",
                HttpStatus.BAD_REQUEST.value(),
                request != null ? request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID) : "-",
                request != null ? request.getAttribute(RequestCorrelationFilter.ATTR_AUTH_USER_ID) : "-",
                cause != null ? cause.getClass().getSimpleName() : ex.getClass().getSimpleName(),
                message);
        return ResponseEntity.badRequest().body(ApiErrorResponse.of("BAD_REQUEST", message));
    }

    @ExceptionHandler(RestoreInvalidArchiveException.class)
    public ResponseEntity<ApiErrorResponse> handleRestoreInvalidArchive(
            RestoreInvalidArchiveException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.BAD_REQUEST, ex.errorCode(), ex);
        return ResponseEntity.badRequest()
                .body(ApiErrorResponse.of(ex.errorCode(), ex.getMessage(), ex.details()));
    }

    @ExceptionHandler(RestoreTargetConflictException.class)
    public ResponseEntity<ApiErrorResponse> handleRestoreTargetConflict(
            RestoreTargetConflictException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.CONFLICT, ex.errorCode(), ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of(ex.errorCode(), ex.getMessage(), ex.details()));
    }

    @ExceptionHandler(CsvPresetException.class)
    public ResponseEntity<ApiErrorResponse> handleCsvPreset(
            CsvPresetException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.UNPROCESSABLE_CONTENT, ex.errorCode(), ex);
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_CONTENT)
                .body(ApiErrorResponse.of(ex.errorCode(), ex.getMessage(), ex.details()));
    }

    @ExceptionHandler(CsvConfigurationException.class)
    public ResponseEntity<ApiErrorResponse> handleCsvConfiguration(
            CsvConfigurationException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.BAD_REQUEST, ex.errorCode(), ex);
        return ResponseEntity.badRequest()
                .body(ApiErrorResponse.of(ex.errorCode(), ex.getMessage(), ex.details()));
    }

    @ExceptionHandler(CsvSessionReuploadRequiredException.class)
    public ResponseEntity<ApiErrorResponse> handleCsvSessionReuploadRequired(
            CsvSessionReuploadRequiredException ex, HttpServletRequest request) {
        logWarn(request, HttpStatus.CONFLICT, ex.errorCode(), ex);
        return ResponseEntity.status(HttpStatus.CONFLICT)
                .body(ApiErrorResponse.of(ex.errorCode(), ex.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> handleBadRequest(
            IllegalArgumentException ex, HttpServletRequest request) {
        if ("MAIL_IMPORT_LIMIT_EXCEEDED".equals(ex.getMessage())) {
            return stableMailImportError(
                    request, HttpStatus.BAD_REQUEST, "MAIL_IMPORT_LIMIT_EXCEEDED", ex);
        }
        logWarn(request, HttpStatus.BAD_REQUEST, "BAD_REQUEST", ex);
        return ResponseEntity.badRequest().body(ApiErrorResponse.of("BAD_REQUEST", ex.getMessage()));
    }

    @ExceptionHandler(RefreshGrantException.class)
    public ResponseEntity<ApiErrorResponse> handleRefreshGrant(
            RefreshGrantException ex, HttpServletRequest request) {
        String errorCode = ex.code().wireCode();
        logWarn(request, HttpStatus.BAD_REQUEST, errorCode, ex);
        return ResponseEntity.badRequest().body(ApiErrorResponse.of(errorCode, ex.getMessage()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<ApiErrorResponse> handleResponseStatus(
            ResponseStatusException ex, HttpServletRequest request) {
        HttpStatus status = HttpStatus.valueOf(ex.getStatusCode().value());
        String errorCode = status.name();
        String message = ex.getReason() != null ? ex.getReason() : status.getReasonPhrase();
        logWarn(request, status, errorCode, ex);
        return ResponseEntity.status(status).body(ApiErrorResponse.of(errorCode, message));
    }

    /**
     * Ends expired SSE responses without a JSON body so EventSource can reconnect. Other uncommitted
     * async requests retain the framework's service-unavailable status.
     */
    @ExceptionHandler(AsyncRequestTimeoutException.class)
    public ResponseEntity<ApiErrorResponse> handleAsyncTimeout(
            AsyncRequestTimeoutException ex, HttpServletRequest request, HttpServletResponse response) {
        // Step 1: A committed response cannot be replaced; SSE remains a successful event stream.
        if (response.isCommitted() || isEventStreamRequest(request)) {
            if (!response.isCommitted()) {
                response.setContentType(MediaType.TEXT_EVENT_STREAM_VALUE);
            }
            logAsyncTermination(request, ex);
            return null;
        }

        // Step 2: Preserve a timeout failure for ordinary async APIs, without a server-error stack
        // trace.
        logWarn(request, HttpStatus.SERVICE_UNAVAILABLE, "ASYNC_REQUEST_TIMEOUT", ex);
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).build();
    }

    /**
     * Leaves disconnected response channels untouched; unrecognized failures retain the JSON 500
     * contract and server-error logging. The servlet response parameter marks a null return as
     * handled.
     */
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleGeneric(
            Exception ex, HttpServletRequest request, HttpServletResponse response) {
        // Step 1: Only recognized client disconnects are normal termination, not arbitrary I/O
        // failures.
        if (isEventStreamRequest(request)
                && DisconnectedClientHelper.isClientDisconnectedException(ex)) {
            logAsyncTermination(request, ex);
            return null;
        }

        // Step 2: Keep real application and upstream failures visible to clients and operations.
        logError(request, HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR", ex);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(ApiErrorResponse.of("INTERNAL_ERROR", "Internal server error"));
    }

    /** Uses original handler metadata, since MVC clears producible types during error dispatch. */
    private boolean isEventStreamRequest(HttpServletRequest request) {
        Object matchedHandler = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
        return matchedHandler instanceof HandlerMethod handler
                && SseEmitter.class.isAssignableFrom(handler.getReturnType().getParameterType());
    }

    /** Records expected timeout/disconnect lifecycle events without attaching a stack trace. */
    private void logAsyncTermination(HttpServletRequest request, Exception ex) {
        log.debug(
                "HTTP connection ended method={} path={} requestId={} exceptionType={}",
                request.getMethod(),
                request.getRequestURI(),
                request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID),
                ex.getClass().getSimpleName());
    }

    private void logWarn(
            HttpServletRequest request, HttpStatus status, String errorCode, Exception ex) {
        log.warn(
                "HTTP request failed method={} path={} status={} errorCode={} requestId={} authUserId={} message={}",
                request != null ? request.getMethod() : "-",
                request != null ? request.getRequestURI() : "-",
                status.value(),
                errorCode,
                request != null ? request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID) : "-",
                request != null ? request.getAttribute(RequestCorrelationFilter.ATTR_AUTH_USER_ID) : "-",
                ex.getMessage());
    }

    private ResponseEntity<ApiErrorResponse> stableMailImportError(
            HttpServletRequest request, HttpStatus status, String errorCode, Exception exception) {
        log.warn(
                "Mail import request failed status={} errorCode={} requestId={} authUserId={} exceptionType={}",
                status.value(),
                errorCode,
                request != null ? request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID) : "-",
                request != null ? request.getAttribute(RequestCorrelationFilter.ATTR_AUTH_USER_ID) : "-",
                exception.getClass().getSimpleName());
        return ResponseEntity.status(status)
                .body(ApiErrorResponse.of(errorCode, "Mail import request failed"));
    }

    private void logAuthFailure(
            HttpServletRequest request, HttpStatus status, String errorCode, Exception ex) {
        log.warn(
                "HTTP auth failed method={} path={} status={} errorCode={} requestId={} authUserId={} exceptionType={}",
                request != null ? request.getMethod() : "-",
                request != null ? request.getRequestURI() : "-",
                status.value(),
                errorCode,
                request != null ? request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID) : "-",
                request != null ? request.getAttribute(RequestCorrelationFilter.ATTR_AUTH_USER_ID) : "-",
                ex.getClass().getSimpleName());
    }

    private void logError(
            HttpServletRequest request, HttpStatus status, String errorCode, Exception ex) {
        log.error(
                "HTTP request failed method={} path={} status={} errorCode={} requestId={} authUserId={} message={}",
                request != null ? request.getMethod() : "-",
                request != null ? request.getRequestURI() : "-",
                status.value(),
                errorCode,
                request != null ? request.getAttribute(RequestCorrelationFilter.ATTR_REQUEST_ID) : "-",
                request != null ? request.getAttribute(RequestCorrelationFilter.ATTR_AUTH_USER_ID) : "-",
                ex.getMessage(),
                ex);
    }
}
