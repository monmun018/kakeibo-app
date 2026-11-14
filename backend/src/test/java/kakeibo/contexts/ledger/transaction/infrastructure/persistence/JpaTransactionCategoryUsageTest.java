package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class JpaTransactionCategoryUsageTest {
    private final TransactionJpaRepository transactions = mock(TransactionJpaRepository.class);
    private final JpaTransactionCategoryUsage usage = new JpaTransactionCategoryUsage(transactions);

    @Test
    void purgeDelegatesToTransactionOwner() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();

        usage.purgeSoftDeletedForCategory(userId, categoryId);

        verify(transactions).deleteSoftDeletedByUserIdAndCategoryId(userId, categoryId);
    }

    @Test
    void activeUsageIsResolvedByTransactionOwner() {
        UUID userId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        when(transactions.existsActiveByUserIdAndCategoryId(userId, categoryId)).thenReturn(true);

        assertThat(usage.hasActiveTransactionsForCategory(userId, categoryId)).isTrue();
        verify(transactions).existsActiveByUserIdAndCategoryId(userId, categoryId);
    }
}
