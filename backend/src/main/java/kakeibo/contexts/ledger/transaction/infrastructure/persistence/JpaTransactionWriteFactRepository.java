package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountArchivedException;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.transaction.domain.TransactionWriteFactRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionWriteFacts;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Uses locked scalar reads so final transaction validation cannot reuse stale managed entities. */
@Repository
public class JpaTransactionWriteFactRepository implements TransactionWriteFactRepository {

    static final String ACCOUNT_SQL =
            "select id, currency, archived_at from accounts where id = :accountId and user_id = :userId for update";
    static final String CATEGORY_SQL =
            "select id, type from categories where id = :categoryId and user_id = :userId for share";
    private static final int ACCOUNT_ID_COL = 0;
    private static final int ACCOUNT_CURRENCY_COL = 1;
    private static final int ACCOUNT_ARCHIVED_AT_COL = 2;
    private static final int CATEGORY_ID_COL = 0;
    private static final int CATEGORY_TYPE_COL = 1;

    private final EntityManager entityManager;

    /** Creates the write-fact repository over the current transaction's entity manager. */
    public JpaTransactionWriteFactRepository(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** {@inheritDoc} */
    @Override
    @Transactional
    public TransactionWriteFacts lockOwned(UUID userId, UUID accountId, UUID categoryId) {
        Object[] accountRow =
                requireRow(ACCOUNT_SQL, "accountId", accountId, userId, "Account not found");
        if (accountRow[ACCOUNT_ARCHIVED_AT_COL] != null) {
            throw new AccountArchivedException();
        }
        UUID lockedAccountId = (UUID) accountRow[ACCOUNT_ID_COL];
        refreshManagedAccount(lockedAccountId);
        Object[] categoryRow =
                categoryId == null
                        ? null
                        : requireRow(CATEGORY_SQL, "categoryId", categoryId, userId, "Category not found");
        return new TransactionWriteFacts(
                lockedAccountId,
                Currency.of((String) accountRow[ACCOUNT_CURRENCY_COL]),
                categoryRow == null ? null : (UUID) categoryRow[CATEGORY_ID_COL],
                categoryRow == null ? null : CategoryType.of((String) categoryRow[CATEGORY_TYPE_COL]));
    }

    /** Executes one scalar ownership query whose explicit row lock also forces a database read. */
    private Object[] requireRow(
            String sql, String idParameter, UUID id, UUID userId, String notFoundMessage) {
        Query query = entityManager.createNativeQuery(sql);
        query.setParameter(idParameter, id);
        query.setParameter("userId", userId);
        List<?> rows = query.getResultList();
        if (rows.isEmpty()) {
            throw new NotFoundException(notFoundMessage);
        }
        return (Object[]) rows.getFirst();
    }

    /** Refreshes an account already loaded by an outer workflow after the row lock is acquired. */
    private void refreshManagedAccount(UUID accountId) {
        AccountEntity managedAccount = entityManager.find(AccountEntity.class, accountId);
        if (managedAccount != null) {
            entityManager.refresh(managedAccount, LockModeType.PESSIMISTIC_WRITE);
        }
    }
}
