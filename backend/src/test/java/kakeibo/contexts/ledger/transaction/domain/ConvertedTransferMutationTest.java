package kakeibo.contexts.ledger.transaction.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;

class ConvertedTransferMutationTest {
    private final UUID from = UUID.randomUUID();
    private final UUID to = UUID.randomUUID();
    private final OffsetDateTime now = OffsetDateTime.parse("2026-09-05T12:00:00Z");

    private Transaction converted() {
        return Transaction.recordTransfer(
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        from,
                        Currency.JPY,
                        to,
                        Currency.JPY,
                        new Money(new BigDecimal("100"), Currency.JPY),
                        LocalDate.of(2026, 9, 5),
                        "Original note",
                        PostingStatus.POSTED,
                        now)
                .convertToDeletionTransfer(
                        to,
                        Currency.JPY,
                        TransactionType.INCOME,
                        "Deleted wallet",
                        "in",
                        UUID.randomUUID(),
                        now);
    }

    @Test
    void editingAllowedDetailsRetainsTransferOriginAndBalanceEffect() {
        Transaction original = converted();
        Transaction updated =
                original.update(
                        to,
                        Currency.JPY,
                        null,
                        null,
                        null,
                        null,
                        TransactionType.INCOME,
                        new BigDecimal("150"),
                        null,
                        null,
                        "Corrected note",
                        now.plusSeconds(1));
        assertThat(updated.originKind()).isEqualTo("account_deletion_transfer");
        assertThat(updated.originAccountId()).isEqualTo(from);
        assertThat(updated.originAccountName()).isEqualTo("Deleted wallet");
        assertThat(updated.originTransferDirection()).isEqualTo("in");
        assertThat(updated.originOperationId()).isEqualTo(original.originOperationId());
        assertThat(updated.money().amount()).isEqualByComparingTo("150");
        assertThat(updated.withCounterparty("Name").originKind())
                .isEqualTo("account_deletion_transfer");
        assertThat(updated.delete(now.plusSeconds(2)).originKind())
                .isEqualTo("account_deletion_transfer");
    }

    @Test
    void convertedTransferCannotBeReclassifiedAsOrdinarySpending() {
        assertThatThrownBy(
                        () ->
                                converted()
                                        .update(
                                                to,
                                                Currency.JPY,
                                                null,
                                                null,
                                                null,
                                                null,
                                                TransactionType.EXPENSE,
                                                null,
                                                null,
                                                null,
                                                null,
                                                now))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void convertedTransferCannotMoveToAnotherWallet() {
        assertThatThrownBy(
                        () ->
                                converted()
                                        .update(
                                                UUID.randomUUID(),
                                                Currency.JPY,
                                                null,
                                                null,
                                                null,
                                                null,
                                                TransactionType.INCOME,
                                                null,
                                                null,
                                                null,
                                                null,
                                                now))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
