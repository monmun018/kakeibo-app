package kakeibo.contexts.ledger.account.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountUsage.SafeDeletionTransactionOutcome;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class JpaAccountUsageSafeDeletionTest {

    @Mock private TransactionJpaRepository transactions;
    @Mock private AccountJpaRepository accounts;

    private JpaAccountUsage accountUsage;

    private final UUID userId = UUID.randomUUID();
    private final UUID targetAccountId = UUID.randomUUID();
    private final UUID counterpartAccountId = UUID.randomUUID();
    private final OffsetDateTime now = OffsetDateTime.parse("2026-09-05T12:00:00Z");

    private AccountEntity targetAccountEntity;
    private AccountEntity counterpartAccountEntity;

    @BeforeEach
    void setUp() {
        accountUsage = new JpaAccountUsage(transactions, accounts);

        targetAccountEntity = new AccountEntity();
        targetAccountEntity.setId(targetAccountId);
        targetAccountEntity.setUserId(userId);
        targetAccountEntity.setName("Target Account");
        targetAccountEntity.setCurrentBalance(new BigDecimal("1000000"));

        counterpartAccountEntity = new AccountEntity();
        counterpartAccountEntity.setId(counterpartAccountId);
        counterpartAccountEntity.setUserId(userId);
        counterpartAccountEntity.setName("Counterpart Account");
        counterpartAccountEntity.setCurrentBalance(new BigDecimal("500000"));
    }

    @Test
    void findCounterpartAccountIdsExtractsCounterpartsFromTransfers() {
        TransactionEntity transfer1 = new TransactionEntity();
        transfer1.setAccount(targetAccountEntity);
        transfer1.setToAccount(counterpartAccountEntity);

        TransactionEntity transfer2 = new TransactionEntity();
        transfer2.setAccount(counterpartAccountEntity);
        transfer2.setToAccount(targetAccountEntity);

        when(transactions.findActiveTransfersByAccountId(userId, targetAccountId))
                .thenReturn(List.of(transfer1, transfer2));

        Set<UUID> counterparts = accountUsage.findCounterpartAccountIds(userId, targetAccountId);

        assertThat(counterparts).containsExactly(counterpartAccountId);
    }

    @Test
    void findOriginAccountIdsDelegatesToRepository() {
        UUID originId = UUID.randomUUID();
        when(transactions.findOriginAccountIds(userId, targetAccountId)).thenReturn(Set.of(originId));

        Set<UUID> originIds = accountUsage.findOriginAccountIds(userId, targetAccountId);

        assertThat(originIds).containsExactly(originId);
    }

    @Test
    void processSafeDeletionTransactionsWithPreserveCounterpartConvertsTransfersWithoutModifyingBalances() {
        // Transfer 1: Target -> Counterpart (outgoing from target, incoming to counterpart)
        TransactionEntity transferOut = new TransactionEntity();
        transferOut.setId(UUID.randomUUID());
        transferOut.setUserId(userId);
        transferOut.setAccount(targetAccountEntity);
        transferOut.setToAccount(counterpartAccountEntity);
        transferOut.setType("transfer");
        transferOut.setAmount(new BigDecimal("200000"));
        transferOut.setTxnDate(LocalDate.of(2026, 8, 15));

        // Transfer 2: Counterpart -> Target (incoming to target, outgoing from counterpart)
        TransactionEntity transferIn = new TransactionEntity();
        transferIn.setId(UUID.randomUUID());
        transferIn.setUserId(userId);
        transferIn.setAccount(counterpartAccountEntity);
        transferIn.setToAccount(targetAccountEntity);
        transferIn.setType("transfer");
        transferIn.setAmount(new BigDecimal("50000"));
        transferIn.setTxnDate(LocalDate.of(2026, 9, 1));

        // Direct transaction on target account
        TransactionEntity direct = new TransactionEntity();
        direct.setId(UUID.randomUUID());
        direct.setUserId(userId);
        direct.setAccount(targetAccountEntity);
        direct.setType("expense");
        direct.setTxnDate(LocalDate.of(2026, 7, 20));

        when(transactions.findActiveTransfersByAccountId(userId, targetAccountId))
                .thenReturn(List.of(transferOut, transferIn));
        when(transactions.findByUserIdAndAccountId(userId, targetAccountId))
                .thenReturn(List.of(direct));
        when(transactions.deleteAllByUserIdAndAccountId(userId, targetAccountId)).thenReturn(1L);

        UUID operationId = UUID.randomUUID();
        SafeDeletionTransactionOutcome outcome =
                accountUsage.processSafeDeletionTransactions(
                        userId, targetAccountId, "Target Account", "PRESERVE_COUNTERPART", operationId, now);

        assertThat(outcome.convertedTransfersCount()).isEqualTo(2L);
        assertThat(outcome.deletedTransfersCount()).isEqualTo(0L);
        assertThat(outcome.purgedDirectTransactionsCount()).isEqualTo(1L);
        assertThat(outcome.affectedCounterpartAccountIds()).containsExactly(counterpartAccountId);
        assertThat(outcome.affectedMonths())
                .containsExactlyInAnyOrder(
                        YearMonth.of(2026, 8), YearMonth.of(2026, 9), YearMonth.of(2026, 7));

        // Verify transferOut converted to INCOME on counterpart
        assertThat(transferOut.getAccount()).isEqualTo(counterpartAccountEntity);
        assertThat(transferOut.getToAccount()).isNull();
        assertThat(transferOut.getType()).isEqualTo("income");
        assertThat(transferOut.getOriginKind()).isEqualTo("account_deletion_transfer");
        assertThat(transferOut.getOriginAccountId()).isEqualTo(targetAccountId);
        assertThat(transferOut.getOriginAccountName()).isEqualTo("Target Account");
        assertThat(transferOut.getOriginTransferDirection()).isEqualTo("in");
        assertThat(transferOut.getOriginOperationId()).isEqualTo(operationId);
        assertThat(transferOut.getOriginConvertedAt()).isEqualTo(now);

        // Verify transferIn converted to EXPENSE on counterpart
        assertThat(transferIn.getAccount()).isEqualTo(counterpartAccountEntity);
        assertThat(transferIn.getToAccount()).isNull();
        assertThat(transferIn.getType()).isEqualTo("expense");
        assertThat(transferIn.getOriginKind()).isEqualTo("account_deletion_transfer");
        assertThat(transferIn.getOriginAccountId()).isEqualTo(targetAccountId);
        assertThat(transferIn.getOriginAccountName()).isEqualTo("Target Account");
        assertThat(transferIn.getOriginTransferDirection()).isEqualTo("out");
        assertThat(transferIn.getOriginOperationId()).isEqualTo(operationId);
        assertThat(transferIn.getOriginConvertedAt()).isEqualTo(now);

        // Critical invariant: counterpart balance is NEVER updated under PRESERVE_COUNTERPART
        verify(accounts, never()).save(any(AccountEntity.class));
    }

    @Test
    void processSafeDeletionTransactionsWithDeleteRelatedDeletesTransfersAndReversesBalances() {
        // Transfer 1: Target -> Counterpart (outgoing: counterpart received 200,000, reversal is
        // -200,000)
        TransactionEntity transferOut = new TransactionEntity();
        transferOut.setId(UUID.randomUUID());
        transferOut.setUserId(userId);
        transferOut.setAccount(targetAccountEntity);
        transferOut.setToAccount(counterpartAccountEntity);
        transferOut.setType("transfer");
        transferOut.setAmount(new BigDecimal("200000"));
        transferOut.setTxnDate(LocalDate.of(2026, 9, 1));

        // Transfer 2: Counterpart -> Target (incoming: counterpart sent 50,000, reversal is +50,000)
        TransactionEntity transferIn = new TransactionEntity();
        transferIn.setId(UUID.randomUUID());
        transferIn.setUserId(userId);
        transferIn.setAccount(counterpartAccountEntity);
        transferIn.setToAccount(targetAccountEntity);
        transferIn.setType("transfer");
        transferIn.setAmount(new BigDecimal("50000"));
        transferIn.setTxnDate(LocalDate.of(2026, 9, 2));

        when(transactions.findActiveTransfersByAccountId(userId, targetAccountId))
                .thenReturn(List.of(transferOut, transferIn));
        when(transactions.findByUserIdAndAccountId(userId, targetAccountId)).thenReturn(List.of());
        when(transactions.deleteAllByUserIdAndAccountId(userId, targetAccountId)).thenReturn(0L);
        when(accounts.findById(counterpartAccountId)).thenReturn(Optional.of(counterpartAccountEntity));

        UUID operationId = UUID.randomUUID();
        SafeDeletionTransactionOutcome outcome =
                accountUsage.processSafeDeletionTransactions(
                        userId, targetAccountId, "Target Account", "DELETE_RELATED", operationId, now);

        assertThat(outcome.convertedTransfersCount()).isEqualTo(0L);
        assertThat(outcome.deletedTransfersCount()).isEqualTo(2L);
        assertThat(outcome.purgedDirectTransactionsCount()).isEqualTo(0L);
        assertThat(outcome.affectedCounterpartAccountIds()).containsExactly(counterpartAccountId);

        verify(transactions).delete(transferOut);
        verify(transactions).delete(transferIn);

        // Counterpart balance: 500,000 - 200,000 + 50,000 = 350,000
        assertThat(counterpartAccountEntity.getCurrentBalance()).isEqualByComparingTo("350000");
        verify(accounts).save(counterpartAccountEntity);
    }
}
