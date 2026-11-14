package kakeibo.contexts.imports.mail.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.MailCandidateRepository.LockedCandidate;
import kakeibo.contexts.imports.mail.application.port.CandidateReviewUpdate;
import kakeibo.contexts.ledger.transaction.application.ImportedTransactionValidator;
import kakeibo.contexts.ledger.transaction.application.RecordImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.ValidateImportedTransactionCommand;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mockito;

class MailCandidateCommandServiceTest {

    @Test
    void validatesThenRecordsPendingCandidateBeforePersistingConfirmation() {
        UUID userId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        MailCandidateRepository candidates = mock(MailCandidateRepository.class);
        TransactionCommands transactions = mock(TransactionCommands.class);
        ImportedTransactionValidator validator = mock(ImportedTransactionValidator.class);
        LockedCandidate candidate = candidate(candidateId, "pending");
        CandidateReviewUpdate update = update(accountId);
        when(candidates.findLockedByUserId(userId, candidateId)).thenReturn(Optional.of(candidate));
        when(transactions.recordImportedTransaction(any())).thenReturn(transactionId);
        MailCandidateCommandService service =
                new MailCandidateCommandService(candidates, transactions, validator);

        MailCandidateCommandService.CandidateActionResult result =
                service.confirm(userId, candidateId, 0, update);

        assertThat(result.status()).isEqualTo("CONFIRMED");
        ArgumentCaptor<ValidateImportedTransactionCommand> validationCaptor =
                ArgumentCaptor.forClass(ValidateImportedTransactionCommand.class);
        ArgumentCaptor<RecordImportedTransactionCommand> recordCaptor =
                ArgumentCaptor.forClass(RecordImportedTransactionCommand.class);
        InOrder order = inOrder(candidates, validator, transactions);
        order.verify(candidates).findLockedByUserId(userId, candidateId);
        order.verify(validator).validate(validationCaptor.capture());
        order.verify(transactions).recordImportedTransaction(recordCaptor.capture());
        order.verify(candidates).confirm(eq(candidateId), eq(update), eq(transactionId), eq(1L), any());

        ValidateImportedTransactionCommand validation = validationCaptor.getValue();
        assertThat(validation.userId()).isEqualTo(userId);
        assertThat(validation.accountId()).isEqualTo(accountId);
        assertThat(validation.categoryId()).isNull();
        assertThat(validation.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(validation.money().amount()).isEqualByComparingTo("1200");
        assertThat(validation.money().currency()).isEqualTo(Currency.JPY);
        assertThat(validation.transactionDate()).isEqualTo(LocalDate.of(2026, 8, 9));
        assertThat(validation.postingStatus()).isEqualTo(PostingStatus.PENDING);

        RecordImportedTransactionCommand command = recordCaptor.getValue();
        assertThat(command.userId()).isEqualTo(userId);
        assertThat(command.accountId()).isEqualTo(accountId);
        assertThat(command.categoryId()).isNull();
        assertThat(command.type()).isEqualTo(TransactionType.EXPENSE);
        assertThat(command.money().amount()).isEqualByComparingTo("1200");
        assertThat(command.money().currency()).isEqualTo(Currency.JPY);
        assertThat(command.transactionDate()).isEqualTo(LocalDate.of(2026, 8, 9));
        assertThat(command.counterpartyName()).isEqualTo("Mercari");
        assertThat(command.note()).isEqualTo("reviewed");
        assertThat(command.postingStatus()).isEqualTo(PostingStatus.PENDING);
        assertThat(command.userEdited()).isTrue();
        assertThat(command.idempotencyKey()).isEqualTo("mail-candidate:" + candidateId + ":1");
        assertThat(command.acceptedAt()).isNotNull();
        assertThat(command.source().sourceType()).isEqualTo("mail");
        assertThat(command.source().provider()).isEqualTo("mercari");
        assertThat(command.source().providerAccountRef()).isNull();
        assertThat(command.source().providerTransactionId()).isEqualTo("provider-transaction");
        assertThat(command.source().providerPendingId()).isEqualTo("provider-transaction");
        assertThat(command.source().importSessionId()).isNull();
        assertThat(command.source().sourceFileHash()).isNull();
        assertThat(command.source().sourceRowHash()).isEqualTo("fingerprint");
        assertThat(command.source().dedupeKey()).isNull();
        assertThat(command.source().rawPayloadJson()).isNull();
        assertThat(command.source().firstSeenAt()).isEqualTo(command.acceptedAt());
        assertThat(command.source().lastSeenAt()).isEqualTo(command.acceptedAt());
    }

    @Test
    void postedCandidateDoesNotCarryProviderPendingIdentity() {
        UUID userId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        MailCandidateRepository candidates = mock(MailCandidateRepository.class);
        TransactionCommands transactions = mock(TransactionCommands.class);
        ImportedTransactionValidator validator = mock(ImportedTransactionValidator.class);
        when(candidates.findLockedByUserId(userId, candidateId))
                .thenReturn(Optional.of(candidate(candidateId, "posted")));
        when(transactions.recordImportedTransaction(any())).thenReturn(UUID.randomUUID());
        MailCandidateCommandService service =
                new MailCandidateCommandService(candidates, transactions, validator);

        service.confirm(userId, candidateId, 0, update(UUID.randomUUID()));

        ArgumentCaptor<RecordImportedTransactionCommand> commandCaptor =
                ArgumentCaptor.forClass(RecordImportedTransactionCommand.class);
        ArgumentCaptor<ValidateImportedTransactionCommand> validationCaptor =
                ArgumentCaptor.forClass(ValidateImportedTransactionCommand.class);
        verify(validator).validate(validationCaptor.capture());
        verify(transactions).recordImportedTransaction(commandCaptor.capture());
        assertThat(validationCaptor.getValue().postingStatus()).isEqualTo(PostingStatus.POSTED);
        assertThat(commandCaptor.getValue().postingStatus()).isEqualTo(PostingStatus.POSTED);
        assertThat(commandCaptor.getValue().source().providerPendingId()).isNull();
    }

    @Test
    void translatesLedgerValidationFailureBeforeUpdatingCandidate() {
        UUID userId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        MailCandidateRepository candidates = mock(MailCandidateRepository.class);
        TransactionCommands transactions = mock(TransactionCommands.class);
        ImportedTransactionValidator validator = mock(ImportedTransactionValidator.class);
        when(candidates.findLockedByUserId(userId, candidateId))
                .thenReturn(Optional.of(candidate(candidateId, "pending")));
        Mockito.doThrow(new NotFoundException("Account not found"))
                .when(validator)
                .validate(any());
        MailCandidateCommandService service =
                new MailCandidateCommandService(candidates, transactions, validator);

        assertThatThrownBy(() -> service.update(userId, candidateId, 0, update(UUID.randomUUID())))
                .isInstanceOf(MailImportInvalidCandidateReviewException.class);

        verify(candidates, never()).updateReview(any(), any(), any());
        verifyNoInteractions(transactions);
    }

    @Test
    void translatesLedgerCurrencyFailureBeforeRecordingOrConfirming() {
        UUID userId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        MailCandidateRepository candidates = mock(MailCandidateRepository.class);
        TransactionCommands transactions = mock(TransactionCommands.class);
        ImportedTransactionValidator validator = mock(ImportedTransactionValidator.class);
        when(candidates.findLockedByUserId(userId, candidateId))
                .thenReturn(Optional.of(candidate(candidateId, "pending")));
        Mockito.doThrow(
                        new IllegalArgumentException("Account currency must match transaction currency"))
                .when(validator)
                .validate(any());
        MailCandidateCommandService service =
                new MailCandidateCommandService(candidates, transactions, validator);

        assertThatThrownBy(() -> service.confirm(userId, candidateId, 0, update(UUID.randomUUID())))
                .isInstanceOf(MailImportAccountCurrencyMismatchException.class);

        verifyNoInteractions(transactions);
        verify(candidates, never()).confirm(any(), any(), any(), any(Long.class), any());
    }

    @Test
    void rejectsIncompleteReviewBeforeCallingLedgerValidation() {
        UUID userId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        MailCandidateRepository candidates = mock(MailCandidateRepository.class);
        TransactionCommands transactions = mock(TransactionCommands.class);
        ImportedTransactionValidator validator = mock(ImportedTransactionValidator.class);
        when(candidates.findLockedByUserId(userId, candidateId))
                .thenReturn(Optional.of(candidate(candidateId, "pending")));
        MailCandidateCommandService service =
                new MailCandidateCommandService(candidates, transactions, validator);

        assertThatThrownBy(
                        () ->
                                service.update(
                                        userId,
                                        candidateId,
                                        0,
                                        new CandidateReviewUpdate(
                                                null,
                                                LocalDate.of(2026, 8, 9),
                                                "Mercari",
                                                UUID.randomUUID(),
                                                null,
                                                "reviewed")))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(validator, transactions);
        verify(candidates, never()).updateReview(any(), any(), any());
    }

    @Test
    void confirmWithDefaultsAppliesFallbackAccountAndCategoryWhenCandidateHasNone() {
        UUID userId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID fallbackAccountId = UUID.randomUUID();
        UUID fallbackCategoryId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        MailCandidateRepository candidates = mock(MailCandidateRepository.class);
        TransactionCommands transactions = mock(TransactionCommands.class);
        ImportedTransactionValidator validator = mock(ImportedTransactionValidator.class);
        LockedCandidate candidateWithoutAccount =
                new LockedCandidate(
                        candidateId,
                        0,
                        "PENDING_REVIEW",
                        1,
                        new BigDecimal("1500"),
                        LocalDate.of(2026, 8, 10),
                        "Mercari Store",
                        null,
                        null,
                        "parsed note",
                        "pending",
                        "provider-transaction-2",
                        "fingerprint-2");
        when(candidates.findLockedByUserId(userId, candidateId))
                .thenReturn(Optional.of(candidateWithoutAccount));
        when(transactions.recordImportedTransaction(any())).thenReturn(transactionId);
        MailCandidateCommandService service =
                new MailCandidateCommandService(candidates, transactions, validator);

        MailCandidateCommandService.CandidateActionResult result =
                service.confirmWithDefaults(userId, candidateId, 0, fallbackAccountId, fallbackCategoryId);

        assertThat(result.status()).isEqualTo("CONFIRMED");
        ArgumentCaptor<CandidateReviewUpdate> updateCaptor =
                ArgumentCaptor.forClass(CandidateReviewUpdate.class);
        verify(candidates)
                .confirm(eq(candidateId), updateCaptor.capture(), eq(transactionId), eq(1L), any());
        CandidateReviewUpdate capturedUpdate = updateCaptor.getValue();
        assertThat(capturedUpdate.amount()).isEqualByComparingTo("1500");
        assertThat(capturedUpdate.transactionDate()).isEqualTo(LocalDate.of(2026, 8, 10));
        assertThat(capturedUpdate.merchant()).isEqualTo("Mercari Store");
        assertThat(capturedUpdate.accountId()).isEqualTo(fallbackAccountId);
        assertThat(capturedUpdate.categoryId()).isEqualTo(fallbackCategoryId);
        assertThat(capturedUpdate.note()).isEqualTo("parsed note");
    }

    @Test
    void confirmWithDefaultsPreservesCandidateExistingAccountAndCategory() {
        UUID userId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID existingAccountId = UUID.randomUUID();
        UUID existingCategoryId = UUID.randomUUID();
        UUID fallbackAccountId = UUID.randomUUID();
        UUID fallbackCategoryId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        MailCandidateRepository candidates = mock(MailCandidateRepository.class);
        TransactionCommands transactions = mock(TransactionCommands.class);
        ImportedTransactionValidator validator = mock(ImportedTransactionValidator.class);
        LockedCandidate candidateWithAccount =
                new LockedCandidate(
                        candidateId,
                        0,
                        "PENDING_REVIEW",
                        1,
                        new BigDecimal("2000"),
                        LocalDate.of(2026, 8, 11),
                        "Mercari Item",
                        existingAccountId,
                        existingCategoryId,
                        "my note",
                        "posted",
                        "provider-transaction-3",
                        "fingerprint-3");
        when(candidates.findLockedByUserId(userId, candidateId))
                .thenReturn(Optional.of(candidateWithAccount));
        when(transactions.recordImportedTransaction(any())).thenReturn(transactionId);
        MailCandidateCommandService service =
                new MailCandidateCommandService(candidates, transactions, validator);

        MailCandidateCommandService.CandidateActionResult result =
                service.confirmWithDefaults(userId, candidateId, 0, fallbackAccountId, fallbackCategoryId);

        assertThat(result.status()).isEqualTo("CONFIRMED");
        ArgumentCaptor<CandidateReviewUpdate> updateCaptor =
                ArgumentCaptor.forClass(CandidateReviewUpdate.class);
        verify(candidates)
                .confirm(eq(candidateId), updateCaptor.capture(), eq(transactionId), eq(1L), any());
        CandidateReviewUpdate capturedUpdate = updateCaptor.getValue();
        assertThat(capturedUpdate.accountId()).isEqualTo(existingAccountId);
        assertThat(capturedUpdate.categoryId()).isEqualTo(existingCategoryId);
    }

    @Test
    void confirmWithDefaultsPrioritizesActionLevelOverridesOverExistingCandidateValues() {
        UUID userId = UUID.randomUUID();
        UUID candidateId = UUID.randomUUID();
        UUID existingAccountId = UUID.randomUUID();
        UUID existingCategoryId = UUID.randomUUID();
        UUID overrideAccountId = UUID.randomUUID();
        UUID overrideCategoryId = UUID.randomUUID();
        UUID fallbackAccountId = UUID.randomUUID();
        UUID fallbackCategoryId = UUID.randomUUID();
        UUID transactionId = UUID.randomUUID();
        MailCandidateRepository candidates = mock(MailCandidateRepository.class);
        TransactionCommands transactions = mock(TransactionCommands.class);
        ImportedTransactionValidator validator = mock(ImportedTransactionValidator.class);
        LockedCandidate candidateWithAccount =
                new LockedCandidate(
                        candidateId,
                        0,
                        "PENDING_REVIEW",
                        1,
                        new BigDecimal("2000"),
                        LocalDate.of(2026, 8, 11),
                        "Mercari Item",
                        existingAccountId,
                        existingCategoryId,
                        "my note",
                        "posted",
                        "provider-transaction-3",
                        "fingerprint-3");
        when(candidates.findLockedByUserId(userId, candidateId))
                .thenReturn(Optional.of(candidateWithAccount));
        when(transactions.recordImportedTransaction(any())).thenReturn(transactionId);
        MailCandidateCommandService service =
                new MailCandidateCommandService(candidates, transactions, validator);

        MailCandidateCommandService.CandidateActionResult result =
                service.confirmWithDefaults(
                        userId,
                        candidateId,
                        0,
                        overrideAccountId,
                        overrideCategoryId,
                        fallbackAccountId,
                        fallbackCategoryId);

        assertThat(result.status()).isEqualTo("CONFIRMED");
        ArgumentCaptor<CandidateReviewUpdate> updateCaptor =
                ArgumentCaptor.forClass(CandidateReviewUpdate.class);
        verify(candidates)
                .confirm(eq(candidateId), updateCaptor.capture(), eq(transactionId), eq(1L), any());
        CandidateReviewUpdate capturedUpdate = updateCaptor.getValue();
        assertThat(capturedUpdate.accountId()).isEqualTo(overrideAccountId);
        assertThat(capturedUpdate.categoryId()).isEqualTo(overrideCategoryId);
    }

    private static CandidateReviewUpdate update(UUID accountId) {
        return new CandidateReviewUpdate(
                new BigDecimal("1200"), LocalDate.of(2026, 8, 9), "Mercari", accountId, null, "reviewed");
    }

    private static LockedCandidate candidate(UUID candidateId, String postingStatus) {
        return new LockedCandidate(
                candidateId,
                0,
                "PENDING_REVIEW",
                1,
                new BigDecimal("1000"),
                LocalDate.of(2026, 8, 9),
                "Mercari",
                UUID.randomUUID(),
                null,
                null,
                postingStatus,
                "provider-transaction",
                "fingerprint");
    }
}
