package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.CandidateReviewUpdate;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReviewStore;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReviewStore.LockedCandidate;
import kakeibo.contexts.imports.mail.application.port.MailTransactionCreationPort;
import org.junit.jupiter.api.Test;

class MailImportCandidateServiceTest {

  @Test
  void confirmsAUserOwnedReviewableCandidateAndCreatesItsLedgerTransaction() {
    UUID userId = UUID.randomUUID();
    UUID candidateId = UUID.randomUUID();
    UUID transactionId = UUID.randomUUID();
    MailImportCandidateReviewStore candidates = mock(MailImportCandidateReviewStore.class);
    MailTransactionCreationPort ledger = mock(MailTransactionCreationPort.class);
    LockedCandidate candidate = pendingCandidate(candidateId);
    when(candidates.findLockedByUserId(userId, candidateId)).thenReturn(Optional.of(candidate));
    when(ledger.create(any())).thenReturn(transactionId);

    MailImportCandidateService service = new MailImportCandidateService(candidates, ledger);

    MailImportCandidateService.CandidateActionResult result =
        service.confirm(
            userId,
            candidateId,
            0,
            new CandidateReviewUpdate(
                new BigDecimal("1200"),
                LocalDate.of(2026, 8, 9),
                "Mercari",
                UUID.randomUUID(),
                null,
                "reviewed"));

    assertThat(result.status()).isEqualTo("CONFIRMED");
  }

  @Test
  void rejectsInvalidReviewBeforeMutatingCandidate() {
    UUID userId = UUID.randomUUID();
    UUID candidateId = UUID.randomUUID();
    MailImportCandidateReviewStore candidates = mock(MailImportCandidateReviewStore.class);
    MailTransactionCreationPort ledger = mock(MailTransactionCreationPort.class);
    when(candidates.findLockedByUserId(userId, candidateId))
        .thenReturn(Optional.of(pendingCandidate(candidateId)));
    doThrow(new MailImportInvalidCandidateReviewException(new IllegalArgumentException("invalid")))
        .when(ledger)
        .validate(any());

    MailImportCandidateService service = new MailImportCandidateService(candidates, ledger);

    assertThatThrownBy(
            () ->
                service.update(
                    userId,
                    candidateId,
                    0,
                    new CandidateReviewUpdate(
                        new BigDecimal("1200"),
                        LocalDate.of(2026, 8, 9),
                        "Mercari",
                        UUID.randomUUID(),
                        null,
                        "reviewed")))
        .isInstanceOf(MailImportInvalidCandidateReviewException.class);

    verify(candidates, never()).updateReview(any(), any(), any());
  }

  private static LockedCandidate pendingCandidate(UUID candidateId) {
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
        "posted",
        "provider-transaction",
        "fingerprint");
  }
}
