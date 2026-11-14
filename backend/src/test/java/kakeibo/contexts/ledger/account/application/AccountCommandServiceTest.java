package kakeibo.contexts.ledger.account.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory.IdentityUserView;
import kakeibo.contexts.ledger.account.application.AccountCommandService.CreateAccountCommand;
import kakeibo.contexts.ledger.account.application.AccountCommandService.DeleteAccountCommand;
import kakeibo.contexts.ledger.account.application.AccountCommandService.UpdateAccountCommand;
import kakeibo.contexts.ledger.account.domain.AccountCurrencyCannotChangeException;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanup;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.transaction.application.RecordEntryCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class AccountCommandServiceTest {

    @Mock private IdentityUserDirectory identityUserDirectory;
    @Mock private AccountRepository accounts;
    @Mock private AccountUsage accountUsage;
    @Mock private TransactionCommands transactionCommands;
    @Mock private TransactionQueryRepository transactionQueries;
    @Mock private AccountSourceCleanupRepository sourceCleanups;
    @Mock private ApplicationEventPublisher events;

    @InjectMocks private AccountCommandService accountCommands;

    @Test
    void exposesACommandOnlyEntryPoint() {
        assertThat(AccountCommandService.class.getSimpleName()).isEqualTo("AccountCommandService");
    }

    @Test
    void create_withInitialBalance_setsBaselineOnAccount() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        IdentityUserView user = new IdentityUserView(userId, "VND");

        WalletAccount walletAccount =
                wallet(accountId, userId, "JPY", BigDecimal.ZERO, AccountProvider.MUFG);
        when(identityUserDirectory.findUserById(userId)).thenReturn(Optional.of(user));
        when(accounts.create(any(WalletAccount.class))).thenReturn(walletAccount);
        when(accounts.requireOwned(userId, accountId))
                .thenReturn(wallet(accountId, userId, "JPY", new BigDecimal("1000"), AccountProvider.MUFG));

        accountCommands.create(
                new CreateAccountCommand(
                        userId,
                        "MUFG Main",
                        AccountType.BANK,
                        Currency.JPY,
                        null,
                        null,
                        new BigDecimal("1000"),
                        AccountProvider.MUFG));

        verify(accounts)
                .save(
                        argThat(
                                account ->
                                        account.id().equals(accountId)
                                                && account.startingBalance().compareTo(new BigDecimal("1000")) == 0
                                                && account.currentBalance().compareTo(new BigDecimal("1000")) == 0
                                                && account.provider() == AccountProvider.MUFG));
        verify(transactionCommands, never()).recordEntry(any(RecordEntryCommand.class));
    }

    @Test
    void create_withZeroInitialBalance_doesNotRecordOpeningBalance() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        IdentityUserView user = new IdentityUserView(userId, "VND");

        WalletAccount walletAccount = wallet(accountId, userId, "JPY", BigDecimal.ZERO, null);
        when(identityUserDirectory.findUserById(userId)).thenReturn(Optional.of(user));
        when(accounts.create(any(WalletAccount.class))).thenReturn(walletAccount);
        when(accounts.requireOwned(userId, accountId)).thenReturn(walletAccount);

        accountCommands.create(
                new CreateAccountCommand(
                        userId, "Cash", AccountType.CASH, Currency.JPY, null, null, BigDecimal.ZERO));

        verify(transactionCommands, never()).recordEntry(any(RecordEntryCommand.class));
        verify(accounts, never()).save(any());
    }

    @Test
    void update_rejectsCurrencyChangeAfterTransactionsExist() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        when(accounts.requireOwned(userId, accountId))
                .thenReturn(wallet(accountId, userId, "JPY", BigDecimal.ZERO, null));
        when(accountUsage.hasTransactions(userId, accountId)).thenReturn(true);

        assertThatThrownBy(
                        () ->
                                accountCommands.update(
                                        new UpdateAccountCommand(
                                                userId, accountId, null, null, Currency.USD, null, null, null)))
                .isInstanceOf(AccountCurrencyCannotChangeException.class)
                .hasMessage("Wallet currency cannot change after transactions exist");

        verify(accounts, never()).save(any());
    }

    @Test
    void update_withExplicitNullProvider_clearsExistingProvider() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        WalletAccount current = wallet(accountId, userId, "JPY", BigDecimal.ZERO, AccountProvider.MUFG);
        when(accounts.requireOwned(userId, accountId)).thenReturn(current);
        when(accountUsage.hasTransactions(userId, accountId)).thenReturn(false);

        accountCommands.update(
                new UpdateAccountCommand(
                        userId,
                        accountId,
                        "Bank",
                        AccountType.BANK,
                        Currency.JPY,
                        "wallet",
                        "#0ea5e9",
                        null,
                        null,
                        true));

        verify(accounts)
                .save(argThat(account -> account.id().equals(accountId) && account.provider() == null));
    }

    @Test
    void delete_purgesSoftDeletedTransactionsBeforeDeleteOwned() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        when(accountUsage.purgeSoftDeletedTransactions(userId, accountId)).thenReturn(2L);
        when(accountUsage.hasTransactions(userId, accountId)).thenReturn(false);

        accountCommands.delete(new DeleteAccountCommand(userId, accountId));

        InOrder inOrder = inOrder(accountUsage, sourceCleanups, accounts, events);
        inOrder.verify(accountUsage).purgeSoftDeletedTransactions(userId, accountId);
        inOrder.verify(accountUsage).hasTransactions(userId, accountId);
        inOrder.verify(sourceCleanups).save(argThat(AccountSourceCleanup::isPending));
        inOrder.verify(accounts).deleteOwned(userId, accountId);
        inOrder
                .verify(events)
                .publishEvent(any(AccountCommandService.AccountSourceCleanupRequested.class));
    }

    @Test
    void delete_rejectsAccountsWithExistingTransactionsUsingDomainException() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        when(accountUsage.hasTransactions(userId, accountId)).thenReturn(true);

        assertThatThrownBy(() -> accountCommands.delete(new DeleteAccountCommand(userId, accountId)))
                .isInstanceOf(AccountHasTransactionsException.class)
                .hasMessage("Account has existing transactions");
        verify(accounts, never()).deleteOwned(userId, accountId);
    }

    private WalletAccount wallet(
            UUID accountId,
            UUID userId,
            String currency,
            BigDecimal balanceSnapshot,
            AccountProvider provider) {
        return new WalletAccount(
                accountId,
                userId,
                "Bank",
                AccountType.BANK,
                Currency.of(currency),
                "wallet",
                "#0ea5e9",
                balanceSnapshot,
                LocalDate.now(),
                balanceSnapshot,
                OffsetDateTime.now(),
                OffsetDateTime.now(),
                provider);
    }
}
