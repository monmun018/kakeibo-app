package kakeibo.api.contract;
import static org.assertj.core.api.Assertions.assertThat;

import kakeibo.api.controller.GlobalExceptionHandler;
import kakeibo.api.error.ApiErrorResponse;
import kakeibo.contexts.identity.auth.application.AuthEmailAlreadyRegisteredException;
import kakeibo.contexts.identity.auth.application.AuthGoogleFailedException;
import kakeibo.contexts.identity.auth.application.AuthInvalidCredentialsException;
import kakeibo.contexts.identity.auth.application.AuthRateLimitedException;
import kakeibo.contexts.imports.mail.application.MailImportAccountCurrencyMismatchException;
import kakeibo.contexts.imports.mail.application.MailImportInvalidCandidateReviewException;
import kakeibo.contexts.imports.statement.application.ImportConflictException;
import kakeibo.contexts.ledger.account.application.AccountHasTransactionsException;
import kakeibo.contexts.ledger.account.domain.AccountCurrencyCannotChangeException;
import kakeibo.contexts.ledger.category.application.CategoryHasTransactionsException;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.application.UnprocessableException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockHttpServletRequest;

class GlobalErrorContractTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();
    private final MockHttpServletRequest request = new MockHttpServletRequest("GET", "/test");

    @Test
    void not_found_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleNotFound(new NotFoundException("missing"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("NOT_FOUND");
    }

    @Test
    void conflict_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleConflict(new ConflictException("conflict"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("CONFLICT");
    }

    @Test
    void account_has_transactions_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleAccountHasTransactions(new AccountHasTransactionsException(), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("ACCOUNT_HAS_TRANSACTIONS");
        assertThat(response.getBody().error().message()).isEqualTo("Account has existing transactions");
    }

    @Test
    void category_has_transactions_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleCategoryHasTransactions(
                        new CategoryHasTransactionsException(),
                        request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("CATEGORY_HAS_TRANSACTIONS");
        assertThat(response.getBody().error().message())
                .isEqualTo("Category has existing transactions");
    }

    @Test
    void data_integrity_violation_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleDataIntegrityViolation(
                        new DataIntegrityViolationException("foreign key violation"),
                        request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("DATA_CONFLICT");
        assertThat(response.getBody().error().message())
                .isEqualTo(
                        "Cannot complete operation because the data is still referenced by other records.");
    }

    @Test
    void account_currency_cannot_change_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleAccountCurrencyCannotChange(
                        new AccountCurrencyCannotChangeException(),
                        request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("ACCOUNT_CURRENCY_CANNOT_CHANGE");
        assertThat(response.getBody().error().message())
                .isEqualTo("Wallet currency cannot change after transactions exist");
    }

    @Test
    void import_conflict_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleImportConflict(new ImportConflictException("duplicate"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("IMPORT_CONFLICT");
    }

    @Test
    void mail_import_currency_mismatch_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleMailImportAccountCurrencyMismatch(
                        new MailImportAccountCurrencyMismatchException(
                                new IllegalArgumentException("implementation detail")),
                        request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(response.getBody())
                .isEqualTo(
                        ApiErrorResponse.of(
                                "MAIL_IMPORT_ACCOUNT_CURRENCY_MISMATCH", "Mail import request failed"));
    }

    @Test
    void invalid_mail_candidate_review_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleMailImportInvalidCandidateReview(
                        new MailImportInvalidCandidateReviewException(
                                new IllegalArgumentException("implementation detail")),
                        request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(response.getBody())
                .isEqualTo(
                        ApiErrorResponse.of(
                                "MAIL_IMPORT_INVALID_CANDIDATE_REVIEW", "Mail import request failed"));
    }

    @Test
    void unprocessable_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleUnprocessable(new UnprocessableException("invalid"), request);
        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_CONTENT);
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("UNPROCESSABLE");
    }

    @Test
    void duplicate_registration_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleAuthEmailAlreadyRegistered(
                        new AuthEmailAlreadyRegisteredException(), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody())
                .isEqualTo(
                        ApiErrorResponse.of("AUTH_EMAIL_ALREADY_REGISTERED", "Email already registered"));
    }

    @Test
    void invalid_credentials_contract_is_identical_for_every_rejection() {
        ResponseEntity<ApiErrorResponse> unknownEmail =
                handler.handleAuthInvalidCredentials(new AuthInvalidCredentialsException(), request);
        ResponseEntity<ApiErrorResponse> wrongPassword =
                handler.handleAuthInvalidCredentials(new AuthInvalidCredentialsException(), request);

        assertThat(unknownEmail.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(unknownEmail.getBody())
                .isEqualTo(ApiErrorResponse.of("AUTH_INVALID_CREDENTIALS", "Authentication failed"));
        assertThat(wrongPassword).isEqualTo(unknownEmail);
    }

    @Test
    void auth_rate_limit_contract_is_locked() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleAuthRateLimited(new AuthRateLimitedException(317), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("317");
        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().error().code()).isEqualTo("AUTH_RATE_LIMITED");
        assertThat(response.getBody().error().message()).isEqualTo("Too many authentication attempts");
        assertThat(response.getBody().error().details()).containsEntry("retryAfterSeconds", 317L);
    }

    @Test
    void google_failure_contract_contains_no_provider_details() {
        ResponseEntity<ApiErrorResponse> response =
                handler.handleAuthGoogleFailed(new AuthGoogleFailedException(), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(response.getBody())
                .isEqualTo(ApiErrorResponse.of("AUTH_GOOGLE_FAILED", "Google authentication failed"));
        assertThat(response.getBody().error().details()).isNull();
    }
}
