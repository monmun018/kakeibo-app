package kakeibo.contexts.imports.mail.domain.candidate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class MailImportCandidateTest {

  @Test
  void rejectsStaleVersionWhenReviewingCandidate() {
    var candidate = MailImportCandidate.pending(UUID.randomUUID(), UUID.randomUUID());

    assertThatThrownBy(() -> candidate.defer(1, "USER_DEFERRED"))
        .isInstanceOf(IllegalStateException.class);
  }

  @Test
  void deletionEventDefersOnlyTheMatchingConfirmedTransaction() {
    var transactionId = UUID.randomUUID();
    var candidate = MailImportCandidate.pending(UUID.randomUUID(), UUID.randomUUID());
    candidate.confirm(0, transactionId);

    assertThat(candidate.deferForDeletedTransaction(UUID.randomUUID())).isFalse();
    assertThat(candidate.deferForDeletedTransaction(transactionId)).isTrue();
    assertThat(candidate.status()).isEqualTo(CandidateStatus.DEFERRED);
    assertThat(candidate.confirmationGeneration()).isEqualTo(2);
    assertThat(candidate.version()).isEqualTo(2);
  }
}
