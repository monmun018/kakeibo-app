package kakeibo.contexts.ledger.account.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AccountDeletionPreviewTest {

    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountDeletionFactsProvider deletionFacts =
            mock(AccountDeletionFactsProvider.class);

    private AccountQueryService service;

    private final UUID userId = UUID.randomUUID();
    private final UUID targetAccountId = UUID.randomUUID();
    private final UUID counterpartAccountId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        service = new AccountQueryService(accounts, deletionFacts);
    }

    @Test
    void calculatesPreviewWithTransfersAndBothPolicies() {
        OffsetDateTime now = OffsetDateTime.parse("2026-09-05T12:00:00Z");
        WalletAccount target =
                account(targetAccountId, "Target Wallet", new BigDecimal("1000000"), now, null);
        WalletAccount counterpart =
                account(counterpartAccountId, "Counterpart Wallet", new BigDecimal("500000"), now, null);

        when(accounts.requireOwned(userId, targetAccountId)).thenReturn(target);
        when(accounts.findOwned(userId, counterpartAccountId)).thenReturn(Optional.of(counterpart));

        AccountDeletionFacts.CounterpartTransferFact transferFact =
                new AccountDeletionFacts.CounterpartTransferFact(
                        counterpartAccountId, 2, new BigDecimal("200000"), 1, new BigDecimal("50000"));

        int directCount = 10;
        int transferCount = 2;
        int expenseCount = 7;
        int incomeCount = 3;
        int recurringCount = 1;
        int importSessionCount = 0;
        AccountDeletionFacts facts =
                new AccountDeletionFacts(
                        targetAccountId,
                        directCount,
                        transferCount,
                        expenseCount,
                        incomeCount,
                        recurringCount,
                        importSessionCount,
                        List.of(transferFact),
                        now.plusMinutes(5));

        when(deletionFacts.getFacts(userId, targetAccountId)).thenReturn(facts);

        AccountDeletionPreview preview = service.getDeletionPreview(userId, targetAccountId);

        assertThat(preview.accountId()).isEqualTo(targetAccountId);
        assertThat(preview.accountName()).isEqualTo("Target Wallet");
        assertThat(preview.currentBalance()).isEqualByComparingTo("1000000");
        assertThat(preview.activeTransactionsCount()).isEqualTo(10);
        assertThat(preview.softDeletedTransactionsCount()).isEqualTo(2);
        assertThat(preview.directTransactionsCount()).isEqualTo(7);
        assertThat(preview.transfersCount()).isEqualTo(3);
        assertThat(preview.bankImportRulesCount()).isEqualTo(1);
        assertThat(preview.csvImportSessionsCount()).isEqualTo(0);
        assertThat(preview.eligiblePolicies())
                .containsExactly("PRESERVE_COUNTERPART", "DELETE_RELATED");
        assertThat(preview.blockers()).isEmpty();

        assertThat(preview.affectedWallets()).hasSize(1);
        AccountDeletionPreview.AffectedWalletSummary affected = preview.affectedWallets().getFirst();
        assertThat(affected.counterpartAccountId()).isEqualTo(counterpartAccountId);
        assertThat(affected.counterpartAccountName()).isEqualTo("Counterpart Wallet");
        assertThat(affected.outgoingTransfersCount()).isEqualTo(2);
        assertThat(affected.incomingTransfersCount()).isEqualTo(1);
        // PRESERVE_COUNTERPART: balance delta is unchanged
        assertThat(affected.preserveCounterpartSimulatedBalance()).isEqualByComparingTo("500000");
        // DELETE_RELATED: currentBalance - outgoing(200000) + incoming(50000) = 500000 - 200000 + 50000
        // = 350000
        assertThat(affected.deleteRelatedSimulatedBalance()).isEqualByComparingTo("350000");
        assertThat(preview.previewRevision()).isNotBlank();
    }

    @Test
    void calculatesPreviewWithoutTransfersReturnsNonePolicy() {
        OffsetDateTime now = OffsetDateTime.parse("2026-09-05T12:00:00Z");
        WalletAccount target =
                account(targetAccountId, "Target Wallet", new BigDecimal("1000000"), now, null);

        when(accounts.requireOwned(userId, targetAccountId)).thenReturn(target);

        int directCount = 5;
        int transferCount = 0;
        int expenseCount = 5;
        int incomeCount = 0;
        int recurringCount = 0;
        int importSessionCount = 0;
        AccountDeletionFacts facts =
                new AccountDeletionFacts(
                        targetAccountId,
                        directCount,
                        transferCount,
                        expenseCount,
                        incomeCount,
                        recurringCount,
                        importSessionCount,
                        List.of(),
                        now.plusMinutes(1));

        when(deletionFacts.getFacts(userId, targetAccountId)).thenReturn(facts);

        AccountDeletionPreview preview = service.getDeletionPreview(userId, targetAccountId);

        assertThat(preview.transfersCount()).isZero();
        assertThat(preview.eligiblePolicies()).containsExactly("NONE");
        assertThat(preview.affectedWallets()).isEmpty();
    }

    @Test
    void previewRevisionIsDeterministicAndSensitiveToChanges() {
        OffsetDateTime now = OffsetDateTime.parse("2026-09-05T12:00:00Z");
        String rev1 =
                AccountDeletionPreview.calculateRevision(
                        targetAccountId, new BigDecimal("100000"), 10, 2, now, now.plusMinutes(5));

        String rev2 =
                AccountDeletionPreview.calculateRevision(
                        targetAccountId, new BigDecimal("100000"), 10, 2, now, now.plusMinutes(5));

        String revDifferentActiveCount =
                AccountDeletionPreview.calculateRevision(
                        targetAccountId, new BigDecimal("100000"), 11, 2, now, now.plusMinutes(5));

        String revDifferentTxnTime =
                AccountDeletionPreview.calculateRevision(
                        targetAccountId, new BigDecimal("100000"), 10, 2, now, now.plusMinutes(10));

        assertThat(rev1).isEqualTo(rev2);
        assertThat(rev1).isNotEqualTo(revDifferentActiveCount);
        assertThat(rev1).isNotEqualTo(revDifferentTxnTime);
    }

    @Test
    void rejectsNonExistingAccount() {
        when(accounts.requireOwned(userId, targetAccountId))
                .thenThrow(new NotFoundException("Account not found"));

        assertThatThrownBy(() -> service.getDeletionPreview(userId, targetAccountId))
                .isInstanceOf(NotFoundException.class);
    }

    private WalletAccount account(
            UUID accountId,
            String name,
            BigDecimal balance,
            OffsetDateTime now,
            OffsetDateTime archivedAt) {
        return new WalletAccount(
                accountId,
                userId,
                name,
                AccountType.CASH,
                Currency.VND,
                "wallet",
                "#0ea5e9",
                BigDecimal.ZERO,
                LocalDate.of(2026, 1, 1),
                balance,
                now,
                now,
                null,
                archivedAt);
    }
}
