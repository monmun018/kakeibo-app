package kakeibo.contexts.ledger.transaction.infrastructure.persistence;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountArchivedException;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.transaction.domain.TransactionWriteFacts;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.Test;

class JpaTransactionWriteFactRepositoryTest {

    @Test
    void locksFreshScalarAccountAndCategoryFactsForTheFinalWrite() {
        UUID userId = UUID.fromString("00000000-0000-7000-8000-000000000001");
        UUID accountId = UUID.fromString("00000000-0000-7000-8000-000000000002");
        UUID categoryId = UUID.fromString("00000000-0000-7000-8000-000000000003");
        EntityManager entityManager = mock(EntityManager.class);
        Query accountQuery = mock(Query.class);
        Query categoryQuery = mock(Query.class);
        String accountSql =
                "select id, currency, archived_at from accounts where id = :accountId and user_id = :userId for update";
        String categorySql =
                "select id, type from categories where id = :categoryId and user_id = :userId for share";
        when(entityManager.createNativeQuery(accountSql)).thenReturn(accountQuery);
        when(entityManager.createNativeQuery(categorySql)).thenReturn(categoryQuery);
        when(accountQuery.setParameter("accountId", accountId)).thenReturn(accountQuery);
        when(accountQuery.setParameter("userId", userId)).thenReturn(accountQuery);
        when(categoryQuery.setParameter("categoryId", categoryId)).thenReturn(categoryQuery);
        when(categoryQuery.setParameter("userId", userId)).thenReturn(categoryQuery);
        when(accountQuery.getResultList())
                .thenReturn(Collections.singletonList(new Object[] {accountId, "JPY", null}));
        when(categoryQuery.getResultList())
                .thenReturn(Collections.singletonList(new Object[] {categoryId, "EXPENSE"}));
        AccountEntity managedAccount = new AccountEntity();
        managedAccount.setId(accountId);
        when(entityManager.find(AccountEntity.class, accountId)).thenReturn(managedAccount);

        TransactionWriteFacts facts =
                new JpaTransactionWriteFactRepository(entityManager)
                        .lockOwned(userId, accountId, categoryId);

        assertThat(facts)
                .isEqualTo(
                        new TransactionWriteFacts(accountId, Currency.JPY, categoryId, CategoryType.EXPENSE));
        verify(entityManager).createNativeQuery(accountSql);
        verify(entityManager).createNativeQuery(categorySql);
        verify(entityManager).refresh(managedAccount, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void lockOwnedThrowsWhenAccountIsArchived() {
        UUID userId = UUID.fromString("00000000-0000-7000-8000-000000000001");
        UUID accountId = UUID.fromString("00000000-0000-7000-8000-000000000002");
        EntityManager entityManager = mock(EntityManager.class);
        Query accountQuery = mock(Query.class);
        String accountSql =
                "select id, currency, archived_at from accounts where id = :accountId and user_id = :userId for update";
        when(entityManager.createNativeQuery(accountSql)).thenReturn(accountQuery);
        when(accountQuery.setParameter("accountId", accountId)).thenReturn(accountQuery);
        when(accountQuery.setParameter("userId", userId)).thenReturn(accountQuery);
        when(accountQuery.getResultList())
                .thenReturn(
                        Collections.singletonList(
                                new Object[] {accountId, "JPY", OffsetDateTime.now()}));

        Assertions.assertThatThrownBy(
                        () ->
                                new JpaTransactionWriteFactRepository(entityManager)
                                        .lockOwned(userId, accountId, null))
                .isInstanceOf(AccountArchivedException.class);
    }
}
