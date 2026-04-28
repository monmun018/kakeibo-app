package com.example.kakeibo.contexts.accounts.application;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.inOrder;

import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService.CreateAccountCommand;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService.DeleteAccountCommand;
import com.example.kakeibo.contexts.accounts.application.WalletAccountApplicationService.UpdateAccountCommand;
import com.example.kakeibo.contexts.accounts.application.port.AccountTransactionPort;
import com.example.kakeibo.contexts.accounts.application.port.WalletAccountStorePort;
import com.example.kakeibo.contexts.accounts.domain.AccountType;
import com.example.kakeibo.contexts.accounts.domain.WalletAccount;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort.IdentityUser;
import com.example.kakeibo.sharedkernel.domain.Currency;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class WalletAccountApplicationServiceTest {

    @Mock
    private IdentityUserAccessPort identityUserAccessPort;
    @Mock
    private WalletAccountStorePort walletAccountStorePort;
    @Mock
    private AccountTransactionPort accountTransactionPort;

    @InjectMocks
    private WalletAccountApplicationService walletAccountApplicationService;

    @Test
    void create_withInitialBalance_setsBaselineOnAccount() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        IdentityUser user = new IdentityUser(userId, "user@example.com", null, "hash", null, "USER", "VND", OffsetDateTime.now(), OffsetDateTime.now());

        WalletAccount walletAccount = wallet(accountId, userId, "JPY", BigDecimal.ZERO);
        when(identityUserAccessPort.findById(userId)).thenReturn(java.util.Optional.of(user));
        when(walletAccountStorePort.create(
                        eq(userId),
                        eq("Cash"),
                        eq(AccountType.CASH),
                        eq(Currency.JPY),
                        eq("wallet"),
                        eq("#0ea5e9"),
                        any(OffsetDateTime.class)))
                .thenReturn(walletAccount);
        when(walletAccountStorePort.requireOwned(userId, accountId)).thenReturn(wallet(accountId, userId, "JPY", new BigDecimal("1000")));

        walletAccountApplicationService.create(
                new CreateAccountCommand(userId, "Cash", AccountType.CASH, Currency.JPY, null, null, new BigDecimal("1000")));

        verify(walletAccountStorePort).save(argThat(account ->
                account.id().equals(accountId)
                        && account.startingBalance().compareTo(new BigDecimal("1000")) == 0
                        && account.currentBalance().compareTo(new BigDecimal("1000")) == 0));
        verify(accountTransactionPort, never()).recordEntry(any(), any(), any(), any(), any(), any(), any(), any());
    }

    @Test
    void create_withZeroInitialBalance_doesNotRecordOpeningBalance() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        IdentityUser user = new IdentityUser(userId, "user@example.com", null, "hash", null, "USER", "VND", OffsetDateTime.now(), OffsetDateTime.now());

        WalletAccount walletAccount = wallet(accountId, userId, "JPY", BigDecimal.ZERO);
        when(identityUserAccessPort.findById(userId)).thenReturn(java.util.Optional.of(user));
        when(walletAccountStorePort.create(
                        eq(userId),
                        eq("Cash"),
                        eq(AccountType.CASH),
                        eq(Currency.JPY),
                        eq("wallet"),
                        eq("#0ea5e9"),
                        any(OffsetDateTime.class)))
                .thenReturn(walletAccount);
        when(walletAccountStorePort.requireOwned(userId, accountId)).thenReturn(walletAccount);

        walletAccountApplicationService.create(
                new CreateAccountCommand(userId, "Cash", AccountType.CASH, Currency.JPY, null, null, BigDecimal.ZERO));

        verify(accountTransactionPort, never()).recordEntry(any(), any(), any(), any(), any(), any(), any(), any());
        verify(walletAccountStorePort, never()).save(any());
    }

    @Test
    void update_rejectsCurrencyChangeAfterTransactionsExist() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        when(walletAccountStorePort.requireOwned(userId, accountId))
                .thenReturn(wallet(accountId, userId, "JPY", BigDecimal.ZERO));
        when(walletAccountStorePort.hasTransactions(userId, accountId)).thenReturn(true);

        assertThatThrownBy(() -> walletAccountApplicationService.update(
                        new UpdateAccountCommand(userId, accountId, null, null, Currency.USD, null, null, null)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Wallet currency cannot change after transactions exist");

        verify(walletAccountStorePort, never()).save(any());
    }

    @Test
    void delete_purgesSoftDeletedTransactionsBeforeDeleteOwned() {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();

        when(walletAccountStorePort.purgeSoftDeletedTransactions(userId, accountId)).thenReturn(2L);
        when(walletAccountStorePort.hasTransactions(userId, accountId)).thenReturn(false);

        walletAccountApplicationService.delete(new DeleteAccountCommand(userId, accountId));

        InOrder inOrder = inOrder(walletAccountStorePort);
        inOrder.verify(walletAccountStorePort).purgeSoftDeletedTransactions(userId, accountId);
        inOrder.verify(walletAccountStorePort).hasTransactions(userId, accountId);
        inOrder.verify(walletAccountStorePort).deleteOwned(userId, accountId);
    }

    private WalletAccount wallet(UUID accountId, UUID userId, String currency, BigDecimal balanceSnapshot) {
        return new WalletAccount(
                accountId,
                userId,
                "Cash",
                AccountType.CASH,
                Currency.of(currency),
                "wallet",
                "#0ea5e9",
                balanceSnapshot,
                LocalDate.now(),
                balanceSnapshot,
                OffsetDateTime.now(),
                OffsetDateTime.now());
    }
}
