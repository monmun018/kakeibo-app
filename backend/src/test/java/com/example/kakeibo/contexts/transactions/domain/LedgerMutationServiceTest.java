package com.example.kakeibo.contexts.transactions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LedgerMutationServiceTest {

    private final LedgerMutationService ledgerMutationService = new LedgerMutationService();

    @Test
    void recordSingleEntry_rejectsNonPositiveIncomeAmount() {
        assertThatThrownBy(() -> ledgerMutationService.recordSingleEntry(
                        UUID.randomUUID(),
                        wallet(UUID.randomUUID(), Currency.JPY),
                        null,
                        TransactionType.INCOME,
                        new Money(BigDecimal.ZERO, Currency.JPY),
                        LocalDate.of(2026, 3, 17),
                        "invalid",
                        OffsetDateTime.now()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("amount must be positive");
    }

    @Test
    void updateSingleEntry_normalizesExpenseAndTracksAffectedState() {
        UUID userId = UUID.randomUUID();
        UUID oldAccountId = UUID.randomUUID();
        UUID newAccountId = UUID.randomUUID();
        PostedLedgerEntry currentEntry = new PostedLedgerEntry(
                UUID.randomUUID(),
                userId,
                oldAccountId,
                UUID.randomUUID(),
                EntryType.EXPENSE,
                new BigDecimal("-120"),
                Currency.JPY,
                LocalDate.of(2026, 3, 10),
                "old",
                null,
                OffsetDateTime.now().minusDays(1),
                null,
                null);

        LedgerMutationService.SingleEntryMutation mutation = ledgerMutationService.updateSingleEntry(
                currentEntry,
                wallet(newAccountId, Currency.JPY),
                currentEntry.categoryId(),
                TransactionType.EXPENSE,
                new BigDecimal("250"),
                Currency.JPY,
                LocalDate.of(2026, 3, 17),
                "new");

        assertThat(mutation.updatedEntry().amount()).isEqualByComparingTo("-250");
        assertThat(mutation.updatedEntry().accountId()).isEqualTo(newAccountId);
        assertThat(mutation.updatedEntry().txnDate()).isEqualTo(LocalDate.of(2026, 3, 17));
        assertThat(mutation.affectedAccountIds()).containsExactlyInAnyOrder(oldAccountId, newAccountId);
        assertThat(mutation.affectedTxnDates()).containsExactlyInAnyOrder(
                LocalDate.of(2026, 3, 10),
                LocalDate.of(2026, 3, 17));
    }

    @Test
    void deleteEntries_marksAllEntriesWithDeleteMetadata() {
        OffsetDateTime deletedAt = OffsetDateTime.now();
        UUID deleteBatchId = UUID.randomUUID();
        PostedLedgerEntry first = postedEntry(EntryType.EXPENSE, new BigDecimal("-100"), LocalDate.of(2026, 3, 8));
        PostedLedgerEntry second = postedEntry(EntryType.INCOME, new BigDecimal("200"), LocalDate.of(2026, 3, 9));

        LedgerMutationService.DeleteMutation mutation =
                ledgerMutationService.deleteEntries(List.of(first, second), deletedAt, deleteBatchId);

        assertThat(mutation.deletedEntries()).hasSize(2);
        assertThat(mutation.deletedEntries())
                .allSatisfy(entry -> {
                    assertThat(entry.deletedAt()).isEqualTo(deletedAt);
                    assertThat(entry.deleteBatchId()).isEqualTo(deleteBatchId);
                });
        assertThat(mutation.affectedTxnDates()).containsExactlyInAnyOrder(
                LocalDate.of(2026, 3, 8),
                LocalDate.of(2026, 3, 9));
    }

    private LedgerAccountRef wallet(UUID accountId, Currency currency) {
        return new LedgerAccountRef(
                accountId,
                UUID.randomUUID(),
                currency);
    }

    private PostedLedgerEntry postedEntry(EntryType entryType, BigDecimal amount, LocalDate txnDate) {
        return new PostedLedgerEntry(
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                null,
                entryType,
                amount,
                Currency.JPY,
                txnDate,
                null,
                null,
                OffsetDateTime.now().minusDays(1),
                null,
                null);
    }
}
