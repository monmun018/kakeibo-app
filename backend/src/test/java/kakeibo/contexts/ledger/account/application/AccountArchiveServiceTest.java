package kakeibo.contexts.ledger.account.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.sharedkernel.domain.Currency;
import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

class AccountArchiveServiceTest {
    private final IdentityUserDirectory users = mock(IdentityUserDirectory.class);
    private final AccountRepository accounts = mock(AccountRepository.class);
    private final AccountUsage accountUsage = mock(AccountUsage.class);
    private final TransactionCommands transactionCommands = mock(TransactionCommands.class);
    private final TransactionQueryRepository transactionQueries =
            mock(TransactionQueryRepository.class);
    private final AccountSourceCleanupRepository sourceCleanups =
            mock(AccountSourceCleanupRepository.class);
    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);

    private AccountCommandService commandService;
    private AccountQueryService queryService;

    private final UUID userId = UUID.randomUUID();
    private final UUID accountId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        commandService =
                new AccountCommandService(
                        users,
                        accounts,
                        accountUsage,
                        transactionCommands,
                        transactionQueries,
                        sourceCleanups,
                        events);
        queryService = new AccountQueryService(accounts);
    }

    @Test
    void archiveSetsArchivedAtAndSavesAccount() {
        WalletAccount active = createTestAccount(null);
        when(accounts.requireOwned(userId, accountId)).thenReturn(active);

        commandService.archive(new AccountCommandService.ArchiveAccountCommand(userId, accountId));

        ArgumentCaptor<WalletAccount> captor = ArgumentCaptor.forClass(WalletAccount.class);
        verify(accounts).save(captor.capture());
        WalletAccount saved = captor.getValue();
        assertThat(saved.isArchived()).isTrue();
        assertThat(saved.archivedAt()).isNotNull();
        assertThat(saved.currentBalance()).isEqualByComparingTo(active.currentBalance());
    }

    @Test
    void archiveIsIdempotentWhenAlreadyArchived() {
        OffsetDateTime existingArchiveTime = OffsetDateTime.parse("2026-08-01T10:00:00Z");
        WalletAccount alreadyArchived = createTestAccount(existingArchiveTime);
        when(accounts.requireOwned(userId, accountId)).thenReturn(alreadyArchived);

        WalletAccount result =
                commandService.archive(new AccountCommandService.ArchiveAccountCommand(userId, accountId));

        assertThat(result.isArchived()).isTrue();
        assertThat(result.archivedAt()).isEqualTo(existingArchiveTime);
        verify(accounts, never()).save(any());
    }

    @Test
    void unarchiveClearsArchivedAtAndSavesAccount() {
        OffsetDateTime existingArchiveTime = OffsetDateTime.parse("2026-08-01T10:00:00Z");
        WalletAccount archived = createTestAccount(existingArchiveTime);
        when(accounts.requireOwned(userId, accountId)).thenReturn(archived);

        commandService.unarchive(new AccountCommandService.UnarchiveAccountCommand(userId, accountId));

        ArgumentCaptor<WalletAccount> captor = ArgumentCaptor.forClass(WalletAccount.class);
        verify(accounts).save(captor.capture());
        WalletAccount saved = captor.getValue();
        assertThat(saved.isArchived()).isFalse();
        assertThat(saved.archivedAt()).isNull();
    }

    @Test
    void unarchiveIsIdempotentWhenAlreadyActive() {
        WalletAccount active = createTestAccount(null);
        when(accounts.requireOwned(userId, accountId)).thenReturn(active);

        WalletAccount result =
                commandService.unarchive(
                        new AccountCommandService.UnarchiveAccountCommand(userId, accountId));

        assertThat(result.isArchived()).isFalse();
        verify(accounts, never()).save(any());
    }

    @Test
    void queryServiceSupportsFilteringByStatus() {
        WalletAccount active = createTestAccount(null);
        WalletAccount archived = createTestAccount(OffsetDateTime.now());

        when(accounts.findByUserIdAndStatus(userId, "active")).thenReturn(List.of(active));
        when(accounts.findByUserIdAndStatus(userId, "archived")).thenReturn(List.of(archived));
        when(accounts.findByUserId(userId)).thenReturn(List.of(active, archived));

        List<AccountQueryService.AccountResult> activeResults =
                queryService.listByUser(new AccountQueryService.ListAccountsQuery(userId, "active"));
        assertThat(activeResults).hasSize(1);
        assertThat(activeResults.getFirst().archivedAt()).isNull();

        List<AccountQueryService.AccountResult> archivedResults =
                queryService.listByUser(new AccountQueryService.ListAccountsQuery(userId, "archived"));
        assertThat(archivedResults).hasSize(1);
        assertThat(archivedResults.getFirst().archivedAt()).isNotNull();

        List<AccountQueryService.AccountResult> allResults =
                queryService.listByUser(new AccountQueryService.ListAccountsQuery(userId, "all"));
        assertThat(allResults).hasSize(2);
    }

    @Test
    void cannotChangeStartingBalanceOfAnArchivedEmptyWallet() {
        when(accounts.requireOwned(userId, accountId))
                .thenReturn(createTestAccount(OffsetDateTime.now()));
        var command =
                new AccountCommandService.UpdateAccountCommand(
                        userId, accountId, null, null, null, null, null, new BigDecimal("999"));
        Assertions.assertThatThrownBy(() -> commandService.update(command))
                .isInstanceOf(AccountArchivedException.class);
        verify(accounts, never()).save(any());
    }

    private WalletAccount createTestAccount(OffsetDateTime archivedAt) {
        return new WalletAccount(
                accountId,
                userId,
                "Test Wallet",
                AccountType.CASH,
                Currency.VND,
                "wallet",
                "#0ea5e9",
                BigDecimal.ZERO,
                LocalDate.of(2026, 1, 1),
                new BigDecimal("500000"),
                OffsetDateTime.parse("2026-01-01T00:00:00Z"),
                OffsetDateTime.parse("2026-01-01T00:00:00Z"),
                null,
                archivedAt);
    }
}
