package kakeibo.contexts.imports.mail.domain.candidate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class MailImportCandidateTest {

    @Test
    void rejectsStaleVersionWhenReviewingCandidate() {
        var candidate = pendingCandidate();

        assertThatThrownBy(() -> candidate.defer(1, "USER_DEFERRED"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void deletionEventDefersOnlyTheMatchingConfirmedTransaction() {
        var transactionId = UUID.randomUUID();
        var candidate = pendingCandidate();
        candidate.confirm(0, transactionId);

        assertThat(candidate.deferForDeletedTransaction(UUID.randomUUID())).isFalse();
        assertThat(candidate.deferForDeletedTransaction(transactionId)).isTrue();
        assertThat(candidate.status()).isEqualTo(CandidateStatus.DEFERRED);
        assertThat(candidate.confirmationGeneration()).isEqualTo(2);
        assertThat(candidate.version()).isEqualTo(2);
    }

    @Test
    void retainsImmutableSourceIdentityAcrossReviewTransitions() {
        var candidate = pendingCandidate();
        var fingerprint = candidate.sourceMessageFingerprint();

        candidate.defer(0, "USER_DEFERRED");
        candidate.confirm(1, UUID.randomUUID());

        assertThat(candidate.provider()).isEqualTo("mercari");
        assertThat(candidate.providerMessageType()).isEqualTo("ID_PAYMENT");
        assertThat(candidate.providerTransactionId()).isEqualTo("transaction-123");
        assertThat(candidate.sourceMessageFingerprint()).isSameAs(fingerprint);
    }

    private static MailImportCandidate pendingCandidate() {
        return MailImportCandidate.pending(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "mercari",
                "ID_PAYMENT",
                "transaction-123",
                "fingerprint-123");
    }
}
