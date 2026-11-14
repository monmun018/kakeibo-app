package kakeibo.contexts.ledger.transaction.application;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Serves paged transaction reads from the direct projection repository. */
@Service
public class TransactionQueryService {

    private static final LocalDate DEFAULT_FROM_DATE = LocalDate.of(1970, 1, 1);
    // Open-ended query upper bound horizon when the caller omits toDate.
    private static final int DEFAULT_TO_DATE_YEARS = 100;

    private final TransactionQueryRepository transactions;

    /** Creates the query service over the read-optimized transaction projection. */
    public TransactionQueryService(TransactionQueryRepository transactions) {
        this.transactions = transactions;
    }

    /** Lists transaction projections using the existing default range and paging contract. */
    @Transactional(readOnly = true)
    public PageResult<TransactionReadItem> list(ListTransactionsQuery query) {
        LocalDate fromDate = query.from() != null ? query.from() : DEFAULT_FROM_DATE;
        LocalDate toDate =
                query.to() != null ? query.to() : LocalDate.now().plusYears(DEFAULT_TO_DATE_YEARS);
        TransactionQueryRepository.ReadPage resultPage =
                transactions.search(
                        query.userId(),
                        fromDate,
                        toDate,
                        query.accountId(),
                        query.categoryId(),
                        query.type(),
                        query.query(),
                        query.page(),
                        query.size());

        List<TransactionReadItem> items = resultPage.items().stream().map(this::toReadItem).toList();
        return new PageResult<>(items, resultPage.page(), resultPage.size(), resultPage.total());
    }

    /** Returns single transaction read item or throws NotFoundException. */
    @Transactional(readOnly = true)
    public TransactionReadItem get(UUID userId, UUID transactionId) {
        return transactions
                .findById(userId, transactionId)
                .map(this::toReadItem)
                .orElseThrow(
                        () -> new kakeibo.sharedkernel.application.NotFoundException("Transaction not found"));
    }

    /** Maps a storage-shaped row into the application read projection. */
    private TransactionReadItem toReadItem(TransactionQueryRepository.ReadTransactionRow entity) {
        return new TransactionReadItem(
                entity.transactionId(),
                entity.type(),
                entity.amount(),
                entity.currency(),
                entity.txnDate(),
                entity.accountId(),
                entity.toAccountId(),
                entity.categoryId(),
                entity.counterpartyName(),
                entity.note(),
                entity.postingStatus(),
                entity.source(),
                entity.originKind(),
                entity.originAccountId(),
                entity.originAccountName(),
                entity.originTransferDirection(),
                entity.originOperationId(),
                entity.originConvertedAt());
    }
}
