package kakeibo.contexts.ledger.transaction.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.contexts.ledger.transaction.domain.Money;
import kakeibo.contexts.ledger.transaction.domain.PostingStatus;
import kakeibo.contexts.ledger.transaction.domain.Transaction;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class JpaTransactionRepositoryTest {
    private static final OffsetDateTime NOW = OffsetDateTime.parse("2026-08-12T00:00:00Z");
    private final EntityManager entityManager = mock(EntityManager.class);
    private final TransactionJpaRepository transactions = mock(TransactionJpaRepository.class);
    private final AccountJpaRepository accounts = mock(AccountJpaRepository.class);
    private final CategoryJpaRepository categories = mock(CategoryJpaRepository.class);
    private final JpaTransactionRepository repository =
            new JpaTransactionRepository(entityManager, transactions, accounts, categories);

    @Test
    void savePersistsANewAggregateWithDirectDomainToJpaMapping() {
        UUID transactionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        AccountEntity account = account(accountId, userId, Currency.JPY);
        CategoryEntity category = category(categoryId, userId, CategoryType.EXPENSE);
        when(transactions.findById(transactionId)).thenReturn(Optional.empty());
        when(accounts.findById(accountId)).thenReturn(Optional.of(account));
        when(categories.findById(categoryId)).thenReturn(Optional.of(category));
        Transaction aggregate =
                Transaction.recordEntry(
                        transactionId,
                        userId,
                        accountId,
                        categoryId,
                        CategoryType.EXPENSE,
                        TransactionType.EXPENSE,
                        new Money(new BigDecimal("1500"), Currency.JPY),
                        Currency.JPY,
                        LocalDate.of(2026, 8, 12),
                        "Shop",
                        "Lunch",
                        PostingStatus.PENDING,
                        false,
                        NOW);

        Transaction result = repository.save(aggregate);

        ArgumentCaptor<TransactionEntity> captured = ArgumentCaptor.forClass(TransactionEntity.class);
        verify(entityManager).persist(captured.capture());
        assertThat(captured.getValue().getId()).isEqualTo(transactionId);
        assertThat(captured.getValue().getType()).isEqualTo("expense");
        assertThat(captured.getValue().getOriginKind()).isEqualTo("regular");
        assertThat(captured.getValue().getPostingStatus()).isEqualTo("pending");
        assertThat(result).isEqualTo(aggregate);
    }

    @Test
    void findActiveReconstitutesTheAggregateUsingResolvedRelationshipFacts() {
        UUID transactionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        AccountEntity account = account(UUID.randomUUID(), userId, Currency.USD);
        CategoryEntity category = category(UUID.randomUUID(), userId, CategoryType.INCOME);
        TransactionEntity entity = new TransactionEntity();
        entity.setId(transactionId);
        entity.setUserId(userId);
        entity.setAccount(account);
        entity.setCategory(category);
        entity.setType("income");
        entity.setAmount(new BigDecimal("25"));
        entity.setCurrency("USD");
        entity.setTxnDate(LocalDate.of(2026, 8, 12));
        entity.setPostingStatus("posted");
        entity.setCreatedAt(NOW);
        entity.setUpdatedAt(NOW);
        when(transactions.findByIdAndUserIdAndDeletedAtIsNull(transactionId, userId))
                .thenReturn(Optional.of(entity));

        assertThat(repository.findActive(userId, transactionId))
                .containsInstanceOf(Transaction.class)
                .get()
                .satisfies(
                        aggregate -> {
                            assertThat(aggregate.type()).isEqualTo(TransactionType.INCOME);
                            assertThat(aggregate.money())
                                    .isEqualTo(new Money(new BigDecimal("25"), Currency.USD));
                            assertThat(aggregate.categoryId()).isEqualTo(category.getId());
                        });
    }

    private static AccountEntity account(UUID id, UUID userId, Currency currency) {
        AccountEntity entity = new AccountEntity();
        entity.setId(id);
        entity.setUserId(userId);
        entity.setName("Wallet");
        entity.setType("cash");
        entity.setCurrency(currency.code());
        entity.setStartingBalance(BigDecimal.ZERO);
        entity.setCurrentBalance(BigDecimal.ZERO);
        entity.setCreatedAt(NOW);
        entity.setUpdatedAt(NOW);
        return entity;
    }

    private static CategoryEntity category(UUID id, UUID userId, CategoryType type) {
        CategoryEntity entity = new CategoryEntity();
        entity.setId(id);
        entity.setUserId(userId);
        entity.setName("Category");
        entity.setType(type.value());
        entity.setCreatedAt(NOW);
        entity.setUpdatedAt(NOW);
        return entity;
    }
}
