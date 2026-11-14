package kakeibo.contexts.ledger.account.infrastructure.persistence;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountUsage;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.NotFoundException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Implements account transaction-usage and cleanup operations against Ledger's JPA store. */
@Component
public class JpaAccountUsage implements AccountUsage {
    private static final String PRESERVE_COUNTERPART_POLICY = "PRESERVE_COUNTERPART";
    private static final String DELETE_RELATED_POLICY = "DELETE_RELATED";

    private final TransactionJpaRepository transactions;
    private final AccountJpaRepository accounts;
    private final kakeibo.contexts.ledger.transaction.application.TransactionEvents events;

    /** Creates the JPA-backed account usage boundary with transaction repository. */
    public JpaAccountUsage(TransactionJpaRepository transactions) {
        this(transactions, null);
    }

    /** Creates the JPA-backed account usage boundary with transaction and account repositories. */
    public JpaAccountUsage(TransactionJpaRepository transactions, AccountJpaRepository accounts) {
        this(transactions, accounts, null);
    }

    /** Includes durable transaction deletion and budget event delivery for bulk account deletion. */
    @org.springframework.beans.factory.annotation.Autowired
    public JpaAccountUsage(
            TransactionJpaRepository transactions,
            AccountJpaRepository accounts,
            kakeibo.contexts.ledger.transaction.application.TransactionEvents events) {
        this.transactions = transactions;
        this.accounts = accounts;
        this.events = events;
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasTransactions(UUID userId, UUID accountId) {
        return transactions.existsActiveByUserIdAndAccountId(userId, accountId);
    }

    @Override
    @Transactional
    public long purgeSoftDeletedTransactions(UUID userId, UUID accountId) {
        return transactions.deleteSoftDeletedByUserIdAndAccountId(userId, accountId);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> findOriginAccountIds(UUID userId, UUID accountId) {
        return transactions.findOriginAccountIds(userId, accountId);
    }

    @Override
    @Transactional(readOnly = true)
    public Set<UUID> findCounterpartAccountIds(UUID userId, UUID accountId) {
        List<TransactionEntity> transfers =
                transactions.findActiveTransfersByAccountId(userId, accountId);
        Set<UUID> counterparts = new HashSet<>();
        for (TransactionEntity t : transfers) {
            if (t.getAccount() != null && !t.getAccount().getId().equals(accountId)) {
                counterparts.add(t.getAccount().getId());
            }
            if (t.getToAccount() != null && !t.getToAccount().getId().equals(accountId)) {
                counterparts.add(t.getToAccount().getId());
            }
        }
        return counterparts;
    }

    @Override
    @Transactional
    public SafeDeletionTransactionOutcome processSafeDeletionTransactions(
            UUID userId,
            UUID accountId,
            String accountName,
            String policy,
            UUID operationId,
            OffsetDateTime now) {
        // Step 1: Query active transfers involving the targeted account
        List<TransactionEntity> activeTransfers =
                transactions.findActiveTransfersByAccountId(userId, accountId);

        Set<YearMonth> affectedMonths = new HashSet<>();
        long convertedTransfersCount = 0L;
        long deletedTransfersCount = 0L;
        Set<UUID> affectedCounterpartAccountIds = new HashSet<>();

        // Step 2: Process transfers according to the specified policy
        if (PRESERVE_COUNTERPART_POLICY.equalsIgnoreCase(policy)) {
            for (TransactionEntity transfer : activeTransfers) {
                affectedMonths.add(YearMonth.from(transfer.getTxnDate()));
                AccountEntity survivingAccount;
                String convertedType;
                String direction;
                if (transfer.getAccount().getId().equals(accountId)) {
                    survivingAccount = transfer.getToAccount();
                    convertedType = "income";
                    direction = "in";
                } else {
                    survivingAccount = transfer.getAccount();
                    convertedType = "expense";
                    direction = "out";
                }
                transfer.setAccount(survivingAccount);
                transfer.setToAccount(null);
                transfer.setType(convertedType);
                transfer.setCategory(null);
                transfer.setOriginKind("account_deletion_transfer");
                transfer.setOriginAccountId(accountId);
                transfer.setOriginAccountName(accountName);
                transfer.setOriginTransferDirection(direction);
                transfer.setOriginOperationId(operationId);
                transfer.setOriginConvertedAt(now);
                transfer.setUpdatedAt(now);
                transactions.save(transfer);
                convertedTransfersCount++;
                affectedCounterpartAccountIds.add(survivingAccount.getId());
            }
        } else if (DELETE_RELATED_POLICY.equalsIgnoreCase(policy)) {
            Map<UUID, BigDecimal> counterpartDeltas = new HashMap<>();
            for (TransactionEntity transfer : activeTransfers) {
                affectedMonths.add(YearMonth.from(transfer.getTxnDate()));
                UUID counterpartId;
                BigDecimal delta;
                if (transfer.getAccount().getId().equals(accountId)) {
                    counterpartId = transfer.getToAccount().getId();
                    delta = transfer.getAmount().negate();
                } else {
                    counterpartId = transfer.getAccount().getId();
                    delta = transfer.getAmount();
                }
                counterpartDeltas.merge(counterpartId, delta, BigDecimal::add);
                appendDeletionEvents(transfer, now);
                transactions.delete(transfer);
                deletedTransfersCount++;
                affectedCounterpartAccountIds.add(counterpartId);
            }
            for (Map.Entry<UUID, BigDecimal> entry : counterpartDeltas.entrySet()) {
                UUID cpId = entry.getKey();
                BigDecimal delta = entry.getValue();
                if (delta.signum() != 0 && accounts != null) {
                    AccountEntity cpAccount =
                            accounts.findById(cpId).orElseThrow(() -> new NotFoundException("Account not found"));
                    BigDecimal current =
                            cpAccount.getCurrentBalance() != null
                                    ? cpAccount.getCurrentBalance()
                                    : BigDecimal.ZERO;
                    cpAccount.setCurrentBalance(current.add(delta));
                    cpAccount.setUpdatedAt(now);
                    accounts.save(cpAccount);
                }
            }
        }

        // Step 3: Purge remaining direct transactions of target account and capture affected months
        List<TransactionEntity> remainingDirect =
                transactions.findByUserIdAndAccountId(userId, accountId);
        for (TransactionEntity directTxn : remainingDirect) {
            affectedMonths.add(YearMonth.from(directTxn.getTxnDate()));
            if (directTxn.getDeletedAt() == null) appendDeletionEvents(directTxn, now);
        }
        long purgedDirectCount = transactions.deleteAllByUserIdAndAccountId(userId, accountId);

        // Step 4: Return execution outcome
        List<UUID> sortedCounterparts = affectedCounterpartAccountIds.stream().sorted().toList();
        return new SafeDeletionTransactionOutcome(
                convertedTransfersCount,
                deletedTransfersCount,
                purgedDirectCount,
                sortedCounterparts,
                affectedMonths);
    }

    /** Captures domain facts before purge so consumers never need to read a deleted transaction. */
    private void appendDeletionEvents(TransactionEntity transaction, OffsetDateTime now) {
        if (events == null) return;
        events.append(
                new kakeibo.contexts.ledger.transaction.application.TransactionDeletedV1(
                        UuidGenerator.nextUuid(), transaction.getId(), transaction.getUserId(), now));
        if ("expense".equals(transaction.getType())
                && transaction.getCategory() != null
                && !"account_deletion_transfer".equals(transaction.getOriginKind())) {
            events.append(
                    new kakeibo.contexts.ledger.transaction.application.TransactionBudgetImpactChangedV1(
                            UuidGenerator.nextUuid(),
                            transaction.getId(),
                            transaction.getUserId(),
                            List.of(
                                    new kakeibo.contexts.ledger.transaction.application
                                            .TransactionBudgetImpactChangedV1.AffectedBudgetPeriodV1(
                                            transaction.getCategory().getId(),
                                            YearMonth.from(transaction.getTxnDate()).toString())),
                            now));
        }
    }
}
