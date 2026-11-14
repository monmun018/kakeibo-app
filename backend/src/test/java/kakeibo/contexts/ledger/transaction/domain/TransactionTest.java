package kakeibo.contexts.ledger.transaction.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;

class TransactionTest {

    private static final UUID TRANSACTION_ID =
            UUID.fromString("00000000-0000-7000-8000-000000000001");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000002");
    private static final UUID ACCOUNT_ID = UUID.fromString("00000000-0000-7000-8000-000000000003");
    private static final UUID CATEGORY_ID = UUID.fromString("00000000-0000-7000-8000-000000000004");
    private static final UUID COUNTER_ACCOUNT_ID =
            UUID.fromString("00000000-0000-7000-8000-000000000005");
    private static final LocalDate TRANSACTION_DATE = LocalDate.of(2026, 8, 12);
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-08-12T00:00:00Z");

    @Test
    void reviewsEntryCompatibilityThroughTheSameDomainDecisionUsedByFactories() {
        assertThat(
                        Transaction.reviewEntry(
                                Currency.JPY, CategoryType.EXPENSE, TransactionType.EXPENSE, Currency.JPY))
                .isEqualTo(Transaction.EntryReviewDecision.ACCEPTED);
        assertThat(
                        Transaction.reviewEntry(
                                Currency.JPY, CategoryType.EXPENSE, TransactionType.EXPENSE, Currency.USD))
                .isEqualTo(Transaction.EntryReviewDecision.CURRENCY_MISMATCH);
        assertThat(
                        Transaction.reviewEntry(
                                Currency.JPY, CategoryType.EXPENSE, TransactionType.INCOME, Currency.JPY))
                .isEqualTo(Transaction.EntryReviewDecision.CATEGORY_MISMATCH);
    }

    @Test
    void recordsExpenseWithNormalizedDetailsAndNegativeBalanceImpact() {
        Transaction expense =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        Currency.JPY,
                        TRANSACTION_DATE,
                        "  Store  ",
                        "  Lunch  ",
                        PostingStatus.POSTED,
                        true,
                        NOW);

        assertThat(expense.id()).isEqualTo(TRANSACTION_ID);
        assertThat(expense.counterpartyName()).isEqualTo("Store");
        assertThat(expense.note()).isEqualTo("Lunch");
        assertThat(expense.createdAt()).isEqualTo(NOW);
        assertThat(expense.updatedAt()).isEqualTo(NOW);
        assertThat(expense.deletedAt()).isNull();
        assertThat(expense.balanceImpact())
                .isEqualTo(new BalanceImpact(ACCOUNT_ID, new BigDecimal("-1200"), null, null));
    }

    @Test
    void recordsIncomeWithPositiveBalanceImpact() {
        Transaction income =
                Transaction.recordEntry(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        CATEGORY_ID,
                        CategoryType.INCOME,
                        TransactionType.INCOME,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        Currency.JPY,
                        TRANSACTION_DATE,
                        null,
                        null,
                        PostingStatus.POSTED,
                        false,
                        NOW);

        assertThat(income.balanceImpact())
                .isEqualTo(new BalanceImpact(ACCOUNT_ID, new BigDecimal("1200"), null, null));
    }

    @Test
    void rejectsNonPositiveEntryAmounts() {
        for (BigDecimal invalidAmount : List.of(BigDecimal.ZERO, new BigDecimal("-1"))) {
            assertThatThrownBy(
                            () ->
                                    Transaction.recordEntry(
                                            TRANSACTION_ID,
                                            USER_ID,
                                            ACCOUNT_ID,
                                            CATEGORY_ID,
                                            CategoryType.EXPENSE,
                                            TransactionType.EXPENSE,
                                            new Money(invalidAmount, Currency.JPY),
                                            Currency.JPY,
                                            TRANSACTION_DATE,
                                            null,
                                            null,
                                            PostingStatus.POSTED,
                                            false,
                                            NOW))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("amount must be greater than zero");
        }
    }

    @Test
    void rejectsReconstructedNonPositiveIncomeExpenseAndTransferAmounts() {
        for (TransactionType type :
                List.of(TransactionType.INCOME, TransactionType.EXPENSE, TransactionType.TRANSFER)) {
            UUID toAccountId = type == TransactionType.TRANSFER ? COUNTER_ACCOUNT_ID : null;
            UUID categoryId = type == TransactionType.TRANSFER ? null : CATEGORY_ID;

            assertThatThrownBy(
                            () ->
                                    Transaction.reconstitute(
                                            TRANSACTION_ID,
                                            USER_ID,
                                            ACCOUNT_ID,
                                            Currency.JPY,
                                            toAccountId,
                                            type == TransactionType.TRANSFER ? Currency.JPY : null,
                                            categoryId,
                                            type == TransactionType.INCOME
                                                    ? CategoryType.INCOME
                                                    : type == TransactionType.EXPENSE ? CategoryType.EXPENSE : null,
                                            type,
                                            new Money(BigDecimal.ZERO, Currency.JPY),
                                            TRANSACTION_DATE,
                                            null,
                                            null,
                                            PostingStatus.POSTED,
                                            false,
                                            null,
                                            NOW,
                                            NOW,
                                            null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessage("amount must be greater than zero");
        }
    }

    @Test
    void reconstitutionNormalizesStoredTextThroughTheOnlyPublicReconstructionPath() {
        Transaction restored =
                Transaction.reconstitute(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        Currency.JPY,
                        null,
                        null,
                        CATEGORY_ID,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1200"), Currency.JPY),
                        TRANSACTION_DATE,
                        "  " + "C".repeat(300) + "  ",
                        "  " + "N".repeat(600) + "  ",
                        PostingStatus.POSTED,
                        false,
                        "source:1",
                        NOW,
                        NOW.plusMinutes(1),
                        null);

        assertThat(restored.counterpartyName()).isEqualTo("C".repeat(255));
        assertThat(restored.note()).isEqualTo("N".repeat(500));
        assertThat(restored.idempotencyKey()).isEqualTo("source:1");
    }

    @Test
    void reconstitutionRejectsStoredRelationshipFactsThatViolateEntryInvariants() {
        assertThatThrownBy(
                        () ->
                                Transaction.reconstitute(
                                        TRANSACTION_ID,
                                        USER_ID,
                                        ACCOUNT_ID,
                                        Currency.USD,
                                        null,
                                        null,
                                        CATEGORY_ID,
                                        CategoryType.INCOME,
                                        TransactionType.EXPENSE,
                                        new Money(new BigDecimal("1200"), Currency.JPY),
                                        TRANSACTION_DATE,
                                        null,
                                        null,
                                        PostingStatus.POSTED,
                                        false,
                                        null,
                                        NOW,
                                        NOW,
                                        null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account currency must match transaction currency");

        assertThatThrownBy(
                        () ->
                                Transaction.reconstitute(
                                        TRANSACTION_ID,
                                        USER_ID,
                                        ACCOUNT_ID,
                                        Currency.JPY,
                                        null,
                                        null,
                                        CATEGORY_ID,
                                        CategoryType.INCOME,
                                        TransactionType.EXPENSE,
                                        new Money(new BigDecimal("1200"), Currency.JPY),
                                        TRANSACTION_DATE,
                                        null,
                                        null,
                                        PostingStatus.POSTED,
                                        false,
                                        null,
                                        NOW,
                                        NOW,
                                        null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Category type mismatch");
    }

    @Test
    void reconstitutionRejectsStoredRelationshipFactsThatViolateTransferInvariants() {
        assertThatThrownBy(
                        () ->
                                Transaction.reconstitute(
                                        TRANSACTION_ID,
                                        USER_ID,
                                        ACCOUNT_ID,
                                        Currency.JPY,
                                        COUNTER_ACCOUNT_ID,
                                        Currency.USD,
                                        null,
                                        null,
                                        TransactionType.TRANSFER,
                                        new Money(new BigDecimal("500"), Currency.JPY),
                                        TRANSACTION_DATE,
                                        null,
                                        null,
                                        PostingStatus.POSTED,
                                        true,
                                        null,
                                        NOW,
                                        NOW,
                                        null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer currency must match both accounts");
    }

    @Test
    void rejectsManualTypesAndCategoriesThatDoNotMatchEntryDirection() {
        assertThatThrownBy(
                        () ->
                                recordEntry(
                                        TransactionType.TRANSFER,
                                        CategoryType.EXPENSE,
                                        new Money(BigDecimal.ONE, Currency.JPY),
                                        Currency.JPY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("entryType must be INCOME or EXPENSE");
        assertThatThrownBy(
                        () ->
                                recordEntry(
                                        TransactionType.EXPENSE,
                                        CategoryType.INCOME,
                                        new Money(BigDecimal.ONE, Currency.JPY),
                                        Currency.JPY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Category type mismatch");
        assertThatThrownBy(
                        () ->
                                recordEntry(
                                        TransactionType.INCOME,
                                        CategoryType.EXPENSE,
                                        new Money(BigDecimal.ONE, Currency.JPY),
                                        Currency.JPY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Category type mismatch");
    }

    @Test
    void rejectsEntryCurrencyThatDoesNotMatchItsAccount() {
        assertThatThrownBy(
                        () ->
                                recordEntry(
                                        TransactionType.EXPENSE,
                                        CategoryType.EXPENSE,
                                        new Money(BigDecimal.ONE, Currency.USD),
                                        Currency.JPY))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account currency must match transaction currency");
    }

    @Test
    void recordsTransferWithEqualAndOppositeBalanceImpact() {
        Transaction transfer =
                Transaction.recordTransfer(
                        TRANSACTION_ID,
                        USER_ID,
                        ACCOUNT_ID,
                        Currency.JPY,
                        COUNTER_ACCOUNT_ID,
                        Currency.JPY,
                        new Money(new BigDecimal("500"), Currency.JPY),
                        TRANSACTION_DATE,
                        "  Move funds  ",
                        PostingStatus.POSTED,
                        NOW);

        assertThat(transfer.type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(transfer.categoryId()).isNull();
        assertThat(transfer.note()).isEqualTo("Move funds");
        assertThat(transfer.balanceImpact())
                .isEqualTo(
                        new BalanceImpact(
                                ACCOUNT_ID, new BigDecimal("-500"), COUNTER_ACCOUNT_ID, new BigDecimal("500")));
    }

    @Test
    void rejectsTransferWithSameAccountOrIncompatibleCurrencies() {
        assertThatThrownBy(
                        () ->
                                Transaction.recordTransfer(
                                        TRANSACTION_ID,
                                        USER_ID,
                                        ACCOUNT_ID,
                                        Currency.JPY,
                                        ACCOUNT_ID,
                                        Currency.JPY,
                                        new Money(new BigDecimal("500"), Currency.JPY),
                                        TRANSACTION_DATE,
                                        null,
                                        PostingStatus.POSTED,
                                        NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer accounts must be different");

        assertThatThrownBy(
                        () ->
                                Transaction.recordTransfer(
                                        TRANSACTION_ID,
                                        USER_ID,
                                        ACCOUNT_ID,
                                        Currency.JPY,
                                        COUNTER_ACCOUNT_ID,
                                        Currency.USD,
                                        new Money(new BigDecimal("500"), Currency.JPY),
                                        TRANSACTION_DATE,
                                        null,
                                        PostingStatus.POSTED,
                                        NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer currency must match both accounts");

        assertThatThrownBy(
                        () ->
                                Transaction.recordTransfer(
                                        TRANSACTION_ID,
                                        USER_ID,
                                        ACCOUNT_ID,
                                        Currency.JPY,
                                        COUNTER_ACCOUNT_ID,
                                        Currency.JPY,
                                        new Money(new BigDecimal("500"), Currency.USD),
                                        TRANSACTION_DATE,
                                        null,
                                        PostingStatus.POSTED,
                                        NOW))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer currency must match both accounts");
    }

    @Test
    void updatesMutableDetailsWhilePreservingIdentityAndCreationMetadata() {
        Transaction expense = expense();
        OffsetDateTime updatedAt = NOW.plusMinutes(1);

        Transaction updated =
                expense.update(
                        ACCOUNT_ID,
                        Currency.JPY,
                        null,
                        null,
                        CATEGORY_ID,
                        CategoryType.INCOME,
                        TransactionType.INCOME,
                        new BigDecimal("700"),
                        Currency.JPY,
                        TRANSACTION_DATE.plusDays(1),
                        "  Refund  ",
                        updatedAt);

        assertThat(updated.id()).isEqualTo(expense.id());
        assertThat(updated.userId()).isEqualTo(expense.userId());
        assertThat(updated.money()).isEqualTo(new Money(new BigDecimal("700"), Currency.JPY));
        assertThat(updated.transactionDate()).isEqualTo(TRANSACTION_DATE.plusDays(1));
        assertThat(updated.note()).isEqualTo("Refund");
        assertThat(updated.counterpartyName()).isEqualTo(expense.counterpartyName());
        assertThat(updated.postingStatus()).isEqualTo(expense.postingStatus());
        assertThat(updated.idempotencyKey()).isEqualTo(expense.idempotencyKey());
        assertThat(updated.userEdited()).isTrue();
        assertThat(updated.createdAt()).isEqualTo(expense.createdAt());
        assertThat(updated.updatedAt()).isEqualTo(updatedAt);
        assertThat(updated.deletedAt()).isNull();
    }

    @Test
    void nullUpdateValuesPreserveOptionalMutableDetails() {
        Transaction expense = expense();

        Transaction updated =
                expense.update(
                        expense.accountId(),
                        Currency.JPY,
                        expense.toAccountId(),
                        null,
                        expense.categoryId(),
                        CategoryType.EXPENSE,
                        expense.type(),
                        null,
                        null,
                        null,
                        null,
                        NOW.plusMinutes(1));

        assertThat(updated.money()).isEqualTo(expense.money());
        assertThat(updated.transactionDate()).isEqualTo(expense.transactionDate());
        assertThat(updated.note()).isEqualTo(expense.note());
    }

    @Test
    void rejectsEntryToEntryUpdateWhenCategoryDirectionDoesNotMatch() {
        Transaction expense = expense();

        assertThatThrownBy(
                        () ->
                                expense.update(
                                        ACCOUNT_ID,
                                        Currency.JPY,
                                        null,
                                        null,
                                        CATEGORY_ID,
                                        CategoryType.EXPENSE,
                                        TransactionType.INCOME,
                                        null,
                                        null,
                                        null,
                                        null,
                                        NOW.plusMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Category type mismatch");
    }

    @Test
    void changesEntryToTransferWhenBothResolvedAccountsSupportTheCurrency() {
        Transaction updated =
                expense()
                        .update(
                                ACCOUNT_ID,
                                Currency.JPY,
                                COUNTER_ACCOUNT_ID,
                                Currency.JPY,
                                null,
                                null,
                                TransactionType.TRANSFER,
                                new BigDecimal("500"),
                                null,
                                null,
                                "Move funds",
                                NOW.plusMinutes(1));

        assertThat(updated.type()).isEqualTo(TransactionType.TRANSFER);
        assertThat(updated.categoryId()).isNull();
        assertThat(updated.balanceImpact())
                .isEqualTo(
                        new BalanceImpact(
                                ACCOUNT_ID, new BigDecimal("-500"), COUNTER_ACCOUNT_ID, new BigDecimal("500")));
    }

    @Test
    void changesTransferToEntryWhenResolvedCategoryAndAccountMatchTheNewDirection() {
        Transaction transfer = transfer();

        Transaction updated =
                transfer.update(
                        COUNTER_ACCOUNT_ID,
                        Currency.JPY,
                        null,
                        null,
                        CATEGORY_ID,
                        CategoryType.INCOME,
                        TransactionType.INCOME,
                        new BigDecimal("500"),
                        null,
                        null,
                        "Refund",
                        NOW.plusMinutes(1));

        assertThat(updated.type()).isEqualTo(TransactionType.INCOME);
        assertThat(updated.accountId()).isEqualTo(COUNTER_ACCOUNT_ID);
        assertThat(updated.toAccountId()).isNull();
        assertThat(updated.categoryId()).isEqualTo(CATEGORY_ID);
        assertThat(updated.balanceImpact())
                .isEqualTo(new BalanceImpact(COUNTER_ACCOUNT_ID, new BigDecimal("500"), null, null));
    }

    @Test
    void permitsAccountAndCurrencyChangeOnlyWhenTheResolvedAccountMatchesTheMoney() {
        Transaction changedAccountAndCurrency =
                expense()
                        .update(
                                COUNTER_ACCOUNT_ID,
                                Currency.USD,
                                null,
                                null,
                                CATEGORY_ID,
                                CategoryType.EXPENSE,
                                TransactionType.EXPENSE,
                                null,
                                Currency.USD,
                                null,
                                null,
                                NOW.plusMinutes(1));

        assertThat(changedAccountAndCurrency.accountId()).isEqualTo(COUNTER_ACCOUNT_ID);
        assertThat(changedAccountAndCurrency.money().currency()).isEqualTo(Currency.USD);

        assertThatThrownBy(
                        () ->
                                expense()
                                        .update(
                                                COUNTER_ACCOUNT_ID,
                                                Currency.JPY,
                                                null,
                                                null,
                                                CATEGORY_ID,
                                                CategoryType.EXPENSE,
                                                TransactionType.EXPENSE,
                                                null,
                                                Currency.USD,
                                                null,
                                                null,
                                                NOW.plusMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Account currency must match transaction currency");
    }

    @Test
    void rejectsTransferUpdateWhenEitherResolvedAccountCurrencyDoesNotMatch() {
        assertThatThrownBy(
                        () ->
                                transfer()
                                        .update(
                                                ACCOUNT_ID,
                                                Currency.JPY,
                                                COUNTER_ACCOUNT_ID,
                                                Currency.USD,
                                                null,
                                                null,
                                                TransactionType.TRANSFER,
                                                null,
                                                null,
                                                null,
                                                null,
                                                NOW.plusMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Transfer currency must match both accounts");
    }

    @Test
    void softDeletePreservesTransactionFactsAndEndsTheActiveLifecycle() {
        Transaction expense = expense();
        OffsetDateTime deletedAt = NOW.plusMinutes(1);

        Transaction deleted = expense.delete(deletedAt);

        assertThat(deleted.id()).isEqualTo(expense.id());
        assertThat(deleted.money()).isEqualTo(expense.money());
        assertThat(deleted.balanceImpact()).isEqualTo(expense.balanceImpact());
        assertThat(deleted.updatedAt()).isEqualTo(deletedAt);
        assertThat(deleted.deletedAt()).isEqualTo(deletedAt);
        assertThatThrownBy(
                        () ->
                                deleted.update(
                                        deleted.accountId(),
                                        Currency.JPY,
                                        deleted.toAccountId(),
                                        null,
                                        deleted.categoryId(),
                                        CategoryType.EXPENSE,
                                        deleted.type(),
                                        null,
                                        null,
                                        null,
                                        null,
                                        deletedAt.plusMinutes(1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Deleted transaction cannot be updated");
        assertThatThrownBy(() -> deleted.delete(deletedAt.plusMinutes(1)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Transaction is already deleted");
    }

    private static Transaction expense() {
        return Transaction.recordEntry(
                TRANSACTION_ID,
                USER_ID,
                ACCOUNT_ID,
                CATEGORY_ID,
                CategoryType.EXPENSE,
                TransactionType.EXPENSE,
                new Money(new BigDecimal("1200"), Currency.JPY),
                Currency.JPY,
                TRANSACTION_DATE,
                "Store",
                "Lunch",
                PostingStatus.POSTED,
                false,
                NOW);
    }

    private static Transaction transfer() {
        return Transaction.recordTransfer(
                TRANSACTION_ID,
                USER_ID,
                ACCOUNT_ID,
                Currency.JPY,
                COUNTER_ACCOUNT_ID,
                Currency.JPY,
                new Money(new BigDecimal("500"), Currency.JPY),
                TRANSACTION_DATE,
                "Move funds",
                PostingStatus.POSTED,
                NOW);
    }

    private static Transaction recordEntry(
            TransactionType type, CategoryType categoryType, Money money, Currency accountCurrency) {
        return Transaction.recordEntry(
                TRANSACTION_ID,
                USER_ID,
                ACCOUNT_ID,
                CATEGORY_ID,
                categoryType,
                type,
                money,
                accountCurrency,
                TRANSACTION_DATE,
                null,
                null,
                PostingStatus.POSTED,
                false,
                NOW);
    }
}
