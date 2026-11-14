package kakeibo.contexts.ledger.account.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Query;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class JpaAccountRepositoryTest {
    private final EntityManager entityManager = mock(EntityManager.class);
    private final AccountJpaRepository accounts = mock(AccountJpaRepository.class);
    private final JpaAccountRepository repository = new JpaAccountRepository(entityManager, accounts);

    @Test
    void createPersistsEntityAndDelegatesIdentityGenerationToHibernate() {
        WalletAccount account =
                account(null, UUID.randomUUID(), new BigDecimal("1250"), AccountProvider.MUFG);

        repository.create(account);

        ArgumentCaptor<AccountEntity> captured = ArgumentCaptor.forClass(AccountEntity.class);
        verify(entityManager).persist(captured.capture());
        AccountEntity entity = captured.getValue();
        assertThat(entity.getId()).isNull();
        assertThat(entity.getUserId()).isEqualTo(account.userId());
        assertThat(entity.getName()).isEqualTo("Bank");
        assertThat(entity.getType()).isEqualTo("bank");
        assertThat(entity.getCurrency()).isEqualTo("JPY");
        assertThat(entity.getStartingBalance()).isEqualByComparingTo("1250");
        assertThat(entity.getCurrentBalance()).isEqualByComparingTo("1250");
        assertThat(entity.getProvider()).isEqualTo(AccountProvider.MUFG);
    }

    @Test
    void saveCopiesMutableAggregateStateOntoExistingEntity() {
        UUID accountId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        WalletAccount current = account(accountId, userId, BigDecimal.ZERO, null);
        AccountEntity entity = entity(current);
        WalletAccount changed =
                new WalletAccount(
                        accountId,
                        userId,
                        "Bank",
                        AccountType.BANK,
                        Currency.JPY,
                        "bank",
                        "#112233",
                        BigDecimal.TEN,
                        LocalDate.of(2026, 8, 1),
                        new BigDecimal("15"),
                        current.createdAt(),
                        OffsetDateTime.parse("2026-08-13T00:00:00Z"),
                        AccountProvider.MUFG);
        when(accounts.findById(accountId)).thenReturn(Optional.of(entity));
        when(accounts.save(entity)).thenReturn(entity);

        assertThat(repository.save(changed)).isEqualTo(changed);
        assertThat(entity.getName()).isEqualTo("Bank");
        assertThat(entity.getType()).isEqualTo("bank");
        assertThat(entity.getCurrency()).isEqualTo("JPY");
        assertThat(entity.getCurrentBalance()).isEqualByComparingTo("15");
        assertThat(entity.getProvider()).isEqualTo(AccountProvider.MUFG);
    }

    @Test
    void lockAccountsForUpdateUsesDeterministicOrderAndOwnershipFilter() {
        UUID userId = UUID.randomUUID();
        UUID firstId = UUID.fromString("00000000-0000-7000-8000-000000000001");
        UUID secondId = UUID.fromString("00000000-0000-7000-8000-000000000002");
        Query query = mock(Query.class);
        String sql =
                "SELECT id FROM accounts WHERE user_id = :userId AND id IN (:ids) ORDER BY id FOR UPDATE";
        when(entityManager.createNativeQuery(sql)).thenReturn(query);
        when(query.setParameter("userId", userId)).thenReturn(query);
        when(query.setParameter("ids", List.of(firstId, secondId))).thenReturn(query);
        when(query.getResultList()).thenReturn(List.of(firstId));
        AccountEntity managed = new AccountEntity();
        managed.setId(firstId);
        when(entityManager.find(AccountEntity.class, firstId)).thenReturn(managed);

        repository.lockAccountsForUpdate(userId, List.of(secondId, firstId, firstId));

        verify(query).setParameter("userId", userId);
        verify(query).setParameter("ids", List.of(firstId, secondId));
        verify(query).getResultList();
        verify(entityManager).refresh(managed, LockModeType.PESSIMISTIC_WRITE);
    }

    @Test
    void requireOwnedRejectsAnAccountBelongingToAnotherUser() {
        UUID accountId = UUID.randomUUID();
        WalletAccount account = account(accountId, UUID.randomUUID(), BigDecimal.ZERO, null);
        when(accounts.findById(accountId)).thenReturn(Optional.of(entity(account)));

        assertThatThrownBy(() -> repository.requireOwned(UUID.randomUUID(), accountId))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Account not found");
    }

    @Test
    void requireByIdPreservesMissingAccountErrorContract() {
        UUID accountId = UUID.randomUUID();
        when(accounts.findById(accountId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> repository.requireById(accountId))
                .isInstanceOf(NotFoundException.class)
                .hasMessage("Account not found");
    }

    private WalletAccount account(
            UUID id, UUID userId, BigDecimal balance, AccountProvider provider) {
        return new WalletAccount(
                id,
                userId,
                "Bank",
                AccountType.BANK,
                Currency.JPY,
                "wallet",
                "#0ea5e9",
                balance,
                LocalDate.of(2026, 8, 1),
                balance,
                OffsetDateTime.parse("2026-08-01T00:00:00Z"),
                OffsetDateTime.parse("2026-08-12T00:00:00Z"),
                provider);
    }

    private AccountEntity entity(WalletAccount account) {
        AccountEntity entity = new AccountEntity();
        entity.setId(account.id());
        entity.setUserId(account.userId());
        entity.setName(account.name());
        entity.setType(account.type().value());
        entity.setCurrency(account.currency().code());
        entity.setIcon(account.icon());
        entity.setColor(account.color());
        entity.setStartingBalance(account.startingBalance());
        entity.setStartingBalanceAt(account.startingBalanceAt());
        entity.setCurrentBalance(account.currentBalance());
        entity.setCreatedAt(account.createdAt());
        entity.setUpdatedAt(account.updatedAt());
        entity.setProvider(account.provider());
        return entity;
    }
}
