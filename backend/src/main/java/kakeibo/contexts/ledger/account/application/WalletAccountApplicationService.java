package kakeibo.contexts.ledger.account.application;

import com.github.f4b6a3.uuid.UuidCreator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import kakeibo.contexts.ledger.account.application.port.WalletAccountStorePort;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.transaction.application.CanonicalTransactionApplicationService;
import kakeibo.contexts.ledger.transaction.application.RecordEntryCommand;
import kakeibo.contexts.ledger.transaction.application.port.TransactionReadPort;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WalletAccountApplicationService {

  private final IdentityUserAccessPort identityUserAccessPort;
  private final WalletAccountStorePort walletAccountStorePort;
  private final CanonicalTransactionApplicationService transactionCommands;
  private final TransactionReadPort transactionQueries;

  public WalletAccountApplicationService(
      IdentityUserAccessPort identityUserAccessPort,
      WalletAccountStorePort walletAccountStorePort,
      CanonicalTransactionApplicationService transactionCommands,
      TransactionReadPort transactionQueries) {
    this.identityUserAccessPort = identityUserAccessPort;
    this.walletAccountStorePort = walletAccountStorePort;
    this.transactionCommands = transactionCommands;
    this.transactionQueries = transactionQueries;
  }

  @Transactional
  public WalletAccount create(CreateAccountCommand command) {
    identityUserAccessPort
        .findById(command.userId())
        .orElseThrow(() -> new NotFoundException("User not found"));
    OffsetDateTime now = OffsetDateTime.now();
    WalletAccount walletAccount =
        walletAccountStorePort.create(
            command.userId(),
            command.name(),
            command.type(),
            command.currency(),
            command.icon() != null && !command.icon().isBlank() ? command.icon().trim() : "wallet",
            command.color() != null && !command.color().isBlank()
                ? command.color().trim()
                : "#0ea5e9",
            now);

    BigDecimal openingBalance =
        command.startingBalance() != null ? command.startingBalance() : BigDecimal.ZERO;
    if (openingBalance.compareTo(BigDecimal.ZERO) != 0) {
      WalletAccount updated =
          new WalletAccount(
              walletAccount.id(),
              walletAccount.userId(),
              walletAccount.name(),
              walletAccount.type(),
              walletAccount.currency(),
              walletAccount.icon(),
              walletAccount.color(),
              openingBalance,
              LocalDate.now(),
              openingBalance,
              walletAccount.createdAt(),
              now);
      walletAccountStorePort.save(updated);
    }
    return walletAccountStorePort.requireOwned(command.userId(), walletAccount.id());
  }

  @Transactional(readOnly = true)
  public List<WalletAccount> listByUser(ListAccountsQuery query) {
    return walletAccountStorePort.listByUser(query.userId());
  }

  @Transactional
  public WalletAccount update(UpdateAccountCommand command) {
    WalletAccount current =
        walletAccountStorePort.requireOwned(command.userId(), command.accountId());
    Currency requestedCurrency =
        command.currency() != null ? command.currency() : current.currency();
    AccountType requestedType = command.type() != null ? command.type() : current.type();
    current.assertCurrencyCanChangeTo(
        requestedCurrency,
        walletAccountStorePort.hasTransactions(command.userId(), command.accountId()));

    WalletAccount updated =
        current.withMetadata(
            command.name() != null ? command.name() : current.name(),
            requestedType,
            requestedCurrency,
            command.icon() != null
                ? (command.icon().isBlank() ? "wallet" : command.icon().trim())
                : current.icon(),
            command.color() != null
                ? (command.color().isBlank() ? "#0ea5e9" : command.color().trim())
                : current.color(),
            OffsetDateTime.now());
    walletAccountStorePort.save(updated);

    if (command.startingBalance() != null) {
      if (!walletAccountStorePort.hasTransactions(command.userId(), updated.id())) {
        WalletAccount rebalanced =
            new WalletAccount(
                updated.id(),
                updated.userId(),
                updated.name(),
                updated.type(),
                updated.currency(),
                updated.icon(),
                updated.color(),
                command.startingBalance(),
                updated.startingBalanceAt() != null ? updated.startingBalanceAt() : LocalDate.now(),
                command.startingBalance(),
                updated.createdAt(),
                OffsetDateTime.now());
        walletAccountStorePort.save(rebalanced);
      } else {
        applyBalanceAdjustment(
            command.userId(),
            updated.id(),
            command.startingBalance(),
            "Balance adjustment (account update)");
      }
    }
    return walletAccountStorePort.requireOwned(command.userId(), command.accountId());
  }

  @Transactional
  public WalletAccount adjustBalance(AdjustBalanceCommand command) {
    if (command.targetBalance() == null) {
      throw new IllegalArgumentException("targetBalance is required");
    }
    applyBalanceAdjustment(
        command.userId(), command.accountId(), command.targetBalance(), command.note());
    return walletAccountStorePort.requireOwned(command.userId(), command.accountId());
  }

  @Transactional
  public void recalculateBalance(RecalculateBalanceCommand command) {
    WalletAccount walletAccount = walletAccountStorePort.requireById(command.accountId());
    BigDecimal recalculated =
        walletAccount
            .startingBalance()
            .add(transactionQueries.currentNetEffect(walletAccount.id()));
    walletAccountStorePort.save(
        new WalletAccount(
            walletAccount.id(),
            walletAccount.userId(),
            walletAccount.name(),
            walletAccount.type(),
            walletAccount.currency(),
            walletAccount.icon(),
            walletAccount.color(),
            walletAccount.startingBalance(),
            walletAccount.startingBalanceAt(),
            recalculated,
            walletAccount.createdAt(),
            OffsetDateTime.now()));
  }

  @Transactional
  public void delete(DeleteAccountCommand command) {
    walletAccountStorePort.purgeSoftDeletedTransactions(command.userId(), command.accountId());
    if (walletAccountStorePort.hasTransactions(command.userId(), command.accountId())) {
      throw new IllegalArgumentException("Cannot delete account with existing transactions");
    }
    walletAccountStorePort.deleteOwned(command.userId(), command.accountId());
  }

  private void applyBalanceAdjustment(
      UUID userId, UUID accountId, BigDecimal targetBalance, String note) {
    WalletAccount walletAccount = walletAccountStorePort.requireOwned(userId, accountId);
    BigDecimal current =
        walletAccount.currentBalance() != null ? walletAccount.currentBalance() : BigDecimal.ZERO;
    BigDecimal delta = targetBalance.subtract(current);
    if (delta.compareTo(BigDecimal.ZERO) == 0) {
      return;
    }
    recordInternalEntry(
        userId,
        walletAccount,
        delta.signum() >= 0 ? TransactionType.INCOME : TransactionType.EXPENSE,
        delta.abs(),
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
    transactionCommands.recordEntry(
        new RecordEntryCommand(
            userId,
            "sys-" + commandPrefix + "-" + UuidCreator.getTimeOrderedEpoch(),
            walletAccount.id(),
            null,
            entryType,
            amount,
            walletAccount.currency(),
            txnDate,
            note));
  }

  public record CreateAccountCommand(
      UUID userId,
      String name,
      AccountType type,
      Currency currency,
      String icon,
      String color,
      BigDecimal startingBalance) {}

  public record ListAccountsQuery(UUID userId) {}

  public record UpdateAccountCommand(
      UUID userId,
      UUID accountId,
      String name,
      AccountType type,
      Currency currency,
      String icon,
      String color,
      BigDecimal startingBalance) {}

  public record AdjustBalanceCommand(
      UUID userId, UUID accountId, BigDecimal targetBalance, String note) {}

  public record RecalculateBalanceCommand(UUID accountId) {}

  public record DeleteAccountCommand(UUID userId, UUID accountId) {}
}
