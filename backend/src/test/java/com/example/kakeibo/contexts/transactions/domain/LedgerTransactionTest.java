package com.example.kakeibo.contexts.transactions.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.kakeibo.sharedkernel.domain.Currency;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class LedgerTransactionTest {

    @Test
    void singleWalletExpense_normalizesToNegativeAmount() {
        LedgerAccountRef wallet = wallet("JPY");

        LedgerTransaction transaction = LedgerTransaction.singleWallet(
                UUID.randomUUID(),
                wallet,
                null,
                TransactionType.EXPENSE,
                new Money(new BigDecimal("1000"), "JPY"),
                LocalDate.of(2026, 3, 8),
                "Lunch",
                OffsetDateTime.now());

        assertThat(transaction.transactionType()).isEqualTo(TransactionType.EXPENSE);
        assertThat(transaction.entries()).hasSize(1);
        assertThat(transaction.entries().getFirst().money().amount()).isEqualByComparingTo("-1000");
        assertThat(transaction.entries().getFirst().entryType()).isEqualTo(EntryType.EXPENSE);
    }

    @Test
    void transfer_createsBalancedDebitAndCreditEntries() {
        LedgerAccountRef fromWallet = wallet("JPY");
        LedgerAccountRef toWallet = new LedgerAccountRef(
                UUID.randomUUID(),
                fromWallet.userId(),
                Currency.JPY);

        LedgerTransaction transfer = LedgerTransaction.transfer(
                UUID.randomUUID(),
                fromWallet,
                toWallet,
                new Money(new BigDecimal("2500"), "JPY"),
                LocalDate.of(2026, 3, 8),
                "Move money",
                OffsetDateTime.now());

        assertThat(transfer.entries()).hasSize(2);
        assertThat(transfer.entries().get(0).money().amount()).isEqualByComparingTo("-2500");
        assertThat(transfer.entries().get(1).money().amount()).isEqualByComparingTo("2500");
        assertThat(transfer.entries().get(0).transferGroupId()).isEqualTo(transfer.entries().get(1).transferGroupId());
    }

    @Test
    void transfer_rejectsCurrencyMismatch() {
        LedgerAccountRef fromWallet = wallet("JPY");
        LedgerAccountRef toWallet = new LedgerAccountRef(
                UUID.randomUUID(),
                fromWallet.userId(),
                Currency.USD);

        assertThatThrownBy(() -> LedgerTransaction.transfer(
                        UUID.randomUUID(),
                        fromWallet,
                        toWallet,
                        new Money(new BigDecimal("10"), "JPY"),
                        LocalDate.of(2026, 3, 8),
                        "Invalid transfer",
                        OffsetDateTime.now()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Wallet currency must match ledger transaction currency");
    }

    private LedgerAccountRef wallet(String currency) {
        return new LedgerAccountRef(
                UUID.randomUUID(),
                UUID.randomUUID(),
                Currency.of(currency));
    }
}
