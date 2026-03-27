package com.example.kakeibo.contexts.accounts.application;

import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.accounts.application.port.AccountLedgerPort;
import com.example.kakeibo.contexts.accounts.application.port.WalletAccountStorePort;
import com.example.kakeibo.contexts.accounts.domain.AccountType;
import com.example.kakeibo.contexts.accounts.domain.WalletAccount;
import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import com.example.kakeibo.sharedkernel.domain.Currency;
import com.example.kakeibo.contexts.transactions.domain.TransactionType;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletAccountApplicationService {

    private final IdentityUserAccessPort identityUserAccessPort;
    private final WalletAccountStorePort walletAccountStorePort;
    private final AccountLedgerPort accountLedgerPort;
    private final AccountProjectionCoordinator accountProjectionCoordinator;

    public WalletAccountApplicationService(
            IdentityUserAccessPort identityUserAccessPort,
            WalletAccountStorePort walletAccountStorePort,
            AccountLedgerPort accountLedgerPort,
            AccountProjectionCoordinator accountProjectionCoordinator) {
        this.identityUserAccessPort = identityUserAccessPort;
        this.walletAccountStorePort = walletAccountStorePort;
        this.accountLedgerPort = accountLedgerPort;
        this.accountProjectionCoordinator = accountProjectionCoordinator;
    }

    @Transactional
    public WalletAccount create(CreateAccountCommand command) {
        identityUserAccessPort.findById(command.userId())
                .orElseThrow(() -> new NotFoundException("User not found"));
        OffsetDateTime now = OffsetDateTime.now();
        WalletAccount walletAccount = walletAccountStorePort.create(
                command.userId(),
                command.name(),
                command.type(),
                command.currency(),
                command.icon() != null && !command.icon().isBlank() ? command.icon().trim() : "wallet",
                command.color() != null && !command.color().isBlank() ? command.color().trim() : "#0ea5e9",
                now);

        BigDecimal openingBalance = command.balanceSnapshot() != null ? command.balanceSnapshot() : BigDecimal.ZERO;
        if (openingBalance.compareTo(BigDecimal.ZERO) != 0) {
            recordInternalEntry(
                    command.userId(),
                    walletAccount,
                    TransactionType.OPENING_BALANCE,
                    openingBalance,
                    LocalDate.now(),
                    "Initial balance",
                    "account-open");
        }
        return walletAccountStorePort.requireOwned(command.userId(), walletAccount.id());
    }

    @Transactional(readOnly = true)
    public List<WalletAccount> listByUser(ListAccountsQuery query) {
        return walletAccountStorePort.listByUser(query.userId());
    }

    @Transactional
    public WalletAccount update(UpdateAccountCommand command) {
        WalletAccount current = walletAccountStorePort.requireOwned(command.userId(), command.accountId());
        Currency requestedCurrency = command.currency() != null ? command.currency() : current.currency();
        AccountType requestedType = command.type() != null ? command.type() : current.type();
        current.assertCurrencyCanChangeTo(
                requestedCurrency,
                walletAccountStorePort.hasLedgerEntries(command.userId(), command.accountId()));

        WalletAccount updated = current.withMetadata(
                command.name() != null ? command.name() : current.name(),
                requestedType,
                requestedCurrency,
                command.icon() != null ? (command.icon().isBlank() ? "wallet" : command.icon().trim()) : current.icon(),
                command.color() != null ? (command.color().isBlank() ? "#0ea5e9" : command.color().trim()) : current.color(),
                OffsetDateTime.now());
        walletAccountStorePort.save(updated);

        if (command.balanceSnapshot() != null) {
            applyBalanceAdjustment(
                    command.userId(),
                    updated.id(),
                    command.balanceSnapshot(),
                    "Balance adjustment (account update)");
        }
        return walletAccountStorePort.requireOwned(command.userId(), command.accountId());
    }

    @Transactional
    public WalletAccount adjustBalance(AdjustBalanceCommand command) {
        if (command.targetBalance() == null) {
            throw new IllegalArgumentException("targetBalance is required");
        }
        applyBalanceAdjustment(command.userId(), command.accountId(), command.targetBalance(), command.note());
        return walletAccountStorePort.requireOwned(command.userId(), command.accountId());
    }

    @Transactional
    public void recalculateBalance(RecalculateBalanceCommand command) {
        WalletAccount walletAccount = walletAccountStorePort.requireById(command.accountId());
        accountProjectionCoordinator.rebuildBalanceOnly(walletAccount.userId(), walletAccount.id());
    }

    @Transactional
    public void delete(DeleteAccountCommand command) {
        walletAccountStorePort.purgeSoftDeletedLedgerEntries(command.userId(), command.accountId());
        if (walletAccountStorePort.hasLedgerEntries(command.userId(), command.accountId())) {
            throw new IllegalArgumentException("Cannot delete account with existing ledger entries");
        }
        walletAccountStorePort.deleteOwned(command.userId(), command.accountId());
    }

    private void applyBalanceAdjustment(UUID userId, UUID accountId, BigDecimal targetBalance, String note) {
        WalletAccount walletAccount = walletAccountStorePort.requireOwned(userId, accountId);
        accountProjectionCoordinator.rebuildBalanceOnly(userId, accountId);
        WalletAccount latest = walletAccountStorePort.requireOwned(userId, accountId);
        BigDecimal current = latest.balanceSnapshot() != null ? latest.balanceSnapshot() : BigDecimal.ZERO;
        BigDecimal delta = targetBalance.subtract(current);
        if (delta.compareTo(BigDecimal.ZERO) == 0) {
            return;
        }
        recordInternalEntry(
                userId,
                latest,
                TransactionType.ADJUSTMENT,
                delta,
                LocalDate.now(),
                note != null && !note.isBlank() ? note.trim() : "Balance adjustment",
                "account-adjust");
    }

    private void recordInternalEntry(
            UUID userId,
            WalletAccount walletAccount,
            TransactionType entryType,
            BigDecimal amount,
            LocalDate txnDate,
            String note,
            String commandPrefix) {
        accountLedgerPort.recordEntry(
                userId,
                walletAccount.id(),
                entryType,
                amount,
                walletAccount.currency(),
                txnDate,
                note,
                commandPrefix);
        accountProjectionCoordinator.rebuildAfterLedgerWrite(userId, walletAccount.id(), txnDate);
    }

    public record CreateAccountCommand(
            UUID userId,
            String name,
            AccountType type,
            Currency currency,
            String icon,
            String color,
            BigDecimal balanceSnapshot) {
    }

    public record ListAccountsQuery(UUID userId) {
    }

    public record UpdateAccountCommand(
            UUID userId,
            UUID accountId,
            String name,
            AccountType type,
            Currency currency,
            String icon,
            String color,
            BigDecimal balanceSnapshot) {
    }

    public record AdjustBalanceCommand(
            UUID userId,
            UUID accountId,
            BigDecimal targetBalance,
            String note) {
    }

    public record RecalculateBalanceCommand(UUID accountId) {
    }

    public record DeleteAccountCommand(UUID userId, UUID accountId) {
    }
}
