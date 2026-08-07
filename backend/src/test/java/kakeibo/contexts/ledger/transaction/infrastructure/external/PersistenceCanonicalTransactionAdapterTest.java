package kakeibo.contexts.ledger.transaction.infrastructure.external;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.github.f4b6a3.uuid.UuidCreator;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryRepository;
import kakeibo.contexts.ledger.transaction.application.port.CanonicalTransactionPort.NewTransaction;
import kakeibo.contexts.ledger.transaction.application.port.CanonicalTransactionPort.StoredTransaction;
import kakeibo.contexts.ledger.transaction.domain.ReadTransactionType;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionSourceMetadataRepository;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PersistenceCanonicalTransactionAdapterTest {

  private final EntityManager entityManager = mock(EntityManager.class);
  private final TransactionRepository transactionRepository = mock(TransactionRepository.class);
  private final AccountRepository accountRepository = mock(AccountRepository.class);
  private final PersistenceCanonicalTransactionAdapter adapter =
      new PersistenceCanonicalTransactionAdapter(
          entityManager,
          transactionRepository,
          mock(TransactionSourceMetadataRepository.class),
          accountRepository,
          mock(CategoryRepository.class));

  @Test
  void createsTransactionWithApplicationAssignedUuid() {
    UUID transactionId = UuidCreator.getTimeOrderedEpoch();
    UUID accountId = UuidCreator.getTimeOrderedEpoch();
    AccountEntity account = new AccountEntity();
    account.setId(accountId);
    when(accountRepository.findById(accountId)).thenReturn(Optional.of(account));

    StoredTransaction stored =
        adapter.create(
            new NewTransaction(
                transactionId,
                UuidCreator.getTimeOrderedEpoch(),
                accountId,
                null,
                null,
                ReadTransactionType.EXPENSE,
                new BigDecimal("15000"),
                Currency.of("VND"),
                LocalDate.of(2026, 8, 7),
                null,
                "Lunch",
                "posted",
                true,
                null,
                OffsetDateTime.parse("2026-08-07T13:00:00Z"),
                OffsetDateTime.parse("2026-08-07T13:00:00Z"),
                null));

    ArgumentCaptor<TransactionEntity> captured = ArgumentCaptor.forClass(TransactionEntity.class);
    verify(entityManager).persist(captured.capture());
    assertThat(captured.getValue().getId()).isEqualTo(transactionId);
    assertThat(stored.id()).isEqualTo(transactionId);
  }
}
