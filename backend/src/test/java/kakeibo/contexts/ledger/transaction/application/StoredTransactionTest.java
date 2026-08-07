package kakeibo.contexts.ledger.transaction.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.port.CanonicalTransactionPort.StoredTransaction;
import kakeibo.contexts.ledger.transaction.domain.ReadTransactionType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;

class StoredTransactionTest {

  @Test
  void updateDetailsPreservesIdentityAndSourceFields() {
    StoredTransaction current = transaction();
    UUID nextAccountId = UUID.randomUUID();
    OffsetDateTime updatedAt = current.updatedAt().plusDays(1);

    StoredTransaction updated =
        current.updateDetails(
            nextAccountId,
            null,
            null,
            ReadTransactionType.INCOME,
            new BigDecimal("2500"),
            Currency.VND,
            LocalDate.of(2026, 8, 6),
            "updated",
            updatedAt);

    assertThat(updated.id()).isEqualTo(current.id());
    assertThat(updated.userId()).isEqualTo(current.userId());
    assertThat(updated.idempotencyKey()).isEqualTo(current.idempotencyKey());
    assertThat(updated.accountId()).isEqualTo(nextAccountId);
    assertThat(updated.userEdited()).isTrue();
    assertThat(updated.updatedAt()).isEqualTo(updatedAt);
    assertThat(updated.deleted()).isFalse();
  }

  @Test
  void markDeletedPreservesTransactionAndSetsLifecycleTimes() {
    StoredTransaction current = transaction();
    OffsetDateTime deletedAt = current.updatedAt().plusDays(1);

    StoredTransaction deleted = current.markDeleted(deletedAt);

    assertThat(deleted.id()).isEqualTo(current.id());
    assertThat(deleted.amount()).isEqualByComparingTo(current.amount());
    assertThat(deleted.updatedAt()).isEqualTo(deletedAt);
    assertThat(deleted.deletedAt()).isEqualTo(deletedAt);
    assertThat(deleted.deleted()).isTrue();
  }

  private StoredTransaction transaction() {
    OffsetDateTime now = OffsetDateTime.parse("2026-08-06T12:00:00Z");
    return new StoredTransaction(
        UUID.randomUUID(),
        UUID.randomUUID(),
        UUID.randomUUID(),
        null,
        UUID.randomUUID(),
        ReadTransactionType.EXPENSE,
        new BigDecimal("1000"),
        Currency.VND,
        LocalDate.of(2026, 8, 5),
        "Shop",
        "original",
        "posted",
        false,
        "command-1",
        now,
        now,
        null);
  }
}
