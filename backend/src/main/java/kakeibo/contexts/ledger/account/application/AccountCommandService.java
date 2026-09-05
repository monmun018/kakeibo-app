package kakeibo.contexts.ledger.account.application;

import com.github.f4b6a3.uuid.UuidCreator;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanup;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.transaction.application.RecordEntryCommand;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionType;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coordinates account mutations and their required Ledger transaction effects. */
@Service
public class AccountCommandService {
  private static final String DEFAULT_ICON = "wallet";
  private static final String DEFAULT_COLOR = "#0ea5e9";

  private final IdentityUserDirectory users;
  private final AccountRepository accounts;
  private final AccountUsage accountUsage;
  private final TransactionCommands transactionCommands;
  private final TransactionQueryRepository transactionQueries;
  private final AccountSourceCleanupRepository sourceCleanups;
  private final ApplicationEventPublisher events;

  /**
   * Creates the account mutation boundary with the dependencies needed for ownership, balance
   * effects, and durable cleanup coordination.
   */
  public AccountCommandService(
      IdentityUserDirectory users,
      AccountRepository accounts,
      AccountUsage accountUsage,
      TransactionCommands transactionCommands,
      TransactionQueryRepository transactionQueries,
      AccountSourceCleanupRepository sourceCleanups,
      ApplicationEventPublisher events) {
    this.users = users;
    this.accounts = accounts;
    this.accountUsage = accountUsage;
    this.transactionCommands = transactionCommands;
    this.transactionQueries = transactionQueries;
    this.sourceCleanups = sourceCleanups;
    this.events = events;
  }

  /** Creates an account for an existing user and applies the requested opening balance. */
  @Transactional
  public WalletAccount create(CreateAccountCommand command) {
    users.findUserById(command.userId()).orElseThrow(() -> new NotFoundException("User not found"));
    OffsetDateTime now = OffsetDateTime.now();
    BigDecimal openingBalance =
        command.startingBalance() != null ? command.startingBalance() : BigDecimal.ZERO;
    WalletAccount account =
        accounts.create(
            new WalletAccount(
                null,
                command.userId(),
                command.name(),
                command.type(),
                command.currency(),
                defaultIfBlank(command.icon(), DEFAULT_ICON),
                defaultIfBlank(command.color(), DEFAULT_COLOR),
                BigDecimal.ZERO,
                LocalDate.now(),
                BigDecimal.ZERO,
                now,
                now,
                command.provider()));
    if (openingBalance.signum() != 0) {
      accounts.save(withBalance(account, openingBalance, openingBalance, now));
    }
    return accounts.requireOwned(command.userId(), account.id());
  }

  /** Updates account metadata and reconciles a requested starting balance. */
  @Transactional
  public WalletAccount update(UpdateAccountCommand command) {
    WalletAccount current = accounts.requireOwned(command.userId(), command.accountId());
    Currency requestedCurrency =
        command.currency() != null ? command.currency() : current.currency();
    AccountType requestedType = command.type() != null ? command.type() : current.type();
    AccountProvider requestedProvider =
        command.providerSpecified() ? command.provider() : current.provider();
    current.assertCurrencyCanChangeTo(
        requestedCurrency, accountUsage.hasTransactions(command.userId(), command.accountId()));

    WalletAccount updated =
        current.withMetadata(
            command.name() != null ? command.name() : current.name(),
            requestedType,
            requestedCurrency,
            command.icon() != null ? defaultIfBlank(command.icon(), DEFAULT_ICON) : current.icon(),
            command.color() != null
                ? defaultIfBlank(command.color(), DEFAULT_COLOR)
                : current.color(),
            OffsetDateTime.now(),
            requestedProvider);
    accounts.save(updated);

    if (command.startingBalance() != null) {
      if (!accountUsage.hasTransactions(command.userId(), updated.id())) {
        accounts.save(
            withBalance(
                updated,
                command.startingBalance(),
                command.startingBalance(),
                OffsetDateTime.now()));
      } else {
        applyBalanceAdjustment(
            command.userId(),
            updated.id(),
            command.startingBalance(),
            "Balance adjustment (account update)");
      }
    }
    return accounts.requireOwned(command.userId(), command.accountId());
  }

  /** Records an internal Ledger entry that moves an account to the requested balance. */
  @Transactional
  public WalletAccount adjustBalance(AdjustBalanceCommand command) {
    if (command.targetBalance() == null) {
      throw new IllegalArgumentException("targetBalance is required");
    }
    applyBalanceAdjustment(
        command.userId(), command.accountId(), command.targetBalance(), command.note());
    return accounts.requireOwned(command.userId(), command.accountId());
  }

  /**
   * Replaces a stored balance snapshot with the account baseline plus current transaction effect.
   */
  @Transactional
  public void recalculateBalance(RecalculateBalanceCommand command) {
    WalletAccount account = accounts.requireById(command.accountId());
    BigDecimal recalculated =
        account.startingBalance().add(transactionQueries.currentNetEffect(account.id()));
    accounts.save(
        withBalance(account, account.startingBalance(), recalculated, OffsetDateTime.now()));
  }

  /** Archives an owned account so it can no longer receive transactions. */
  @Transactional
  public WalletAccount archive(ArchiveAccountCommand command) {
    // Step 1: Load owned account aggregate
    WalletAccount current = accounts.requireOwned(command.userId(), command.accountId());

    // Step 2: Return idempotently if already archived
    if (current.isArchived()) {
      return current;
    }

    // Step 3: Archive with current timestamp and save
    OffsetDateTime now = OffsetDateTime.now();
    WalletAccount archived = current.archive(now);
    accounts.save(archived);
    return accounts.requireOwned(command.userId(), command.accountId());
  }

  /** Restores an archived owned account back to active status. */
  @Transactional
  public WalletAccount unarchive(UnarchiveAccountCommand command) {
    // Step 1: Load owned account aggregate
    WalletAccount current = accounts.requireOwned(command.userId(), command.accountId());

    // Step 2: Return idempotently if already active
    if (!current.isArchived()) {
      return current;
    }

    // Step 3: Unarchive and save
    OffsetDateTime now = OffsetDateTime.now();
    WalletAccount unarchived = current.unarchive(now);
    accounts.save(unarchived);
    return accounts.requireOwned(command.userId(), command.accountId());
  }

  /** Deletes an owned account only when no active transactions remain. */
  @Transactional
  public void delete(DeleteAccountCommand command) {
    // Step 1: Purge soft-deleted transactions before active transaction check
    accountUsage.purgeSoftDeletedTransactions(command.userId(), command.accountId());

    // Step 2: Reject deletion if active transactions still reference this account
    if (accountUsage.hasTransactions(command.userId(), command.accountId())) {
      throw new AccountHasTransactionsException();
    }

    // Step 3: Record pending account source document cleanup before account deletion
    AccountSourceCleanup cleanup =
        AccountSourceCleanup.pending(command.userId(), command.accountId());
    sourceCleanups.save(cleanup);

    // Step 4: Delete the account and let database cascade cleanup dependent entities (import
    // sessions)
    accounts.deleteOwned(command.userId(), command.accountId());

    // Step 5: Publish event for durable post-commit cleanup of raw source documents
    events.publishEvent(
        new AccountSourceCleanupRequested(cleanup.id(), command.userId(), command.accountId()));
  }

  /** Applies balance fields without changing account metadata or identity. */
  private WalletAccount withBalance(
      WalletAccount account,
      BigDecimal startingBalance,
      BigDecimal currentBalance,
      OffsetDateTime updatedAt) {
    return new WalletAccount(
        account.id(),
        account.userId(),
        account.name(),
        account.type(),
        account.currency(),
        account.icon(),
        account.color(),
        startingBalance,
        account.startingBalanceAt() != null ? account.startingBalanceAt() : LocalDate.now(),
        currentBalance,
        account.createdAt(),
        updatedAt,
        account.provider(),
        account.archivedAt());
  }

  /** Records the delta required to reach a target balance, unless no adjustment is needed. */
  private void applyBalanceAdjustment(
      UUID userId, UUID accountId, BigDecimal targetBalance, String note) {
    WalletAccount account = accounts.requireOwned(userId, accountId);
    if (account.isArchived()) {
      throw new AccountArchivedException();
    }
    BigDecimal current =
        account.currentBalance() != null ? account.currentBalance() : BigDecimal.ZERO;
    BigDecimal delta = targetBalance.subtract(current);
    if (delta.signum() == 0) {
      return;
    }
    transactionCommands.recordEntry(
        new RecordEntryCommand(
            userId,
            "sys-account-adjust-" + UuidCreator.getTimeOrderedEpoch(),
            account.id(),
            null,
            delta.signum() >= 0 ? TransactionType.INCOME : TransactionType.EXPENSE,
            delta.abs(),
            account.currency(),
            LocalDate.now(),
            defaultIfBlank(note, "Balance adjustment")));
  }

  /** Normalizes optional display metadata while preserving the established API defaults. */
  private static String defaultIfBlank(String value, String defaultValue) {
    return value != null && !value.isBlank() ? value.trim() : defaultValue;
  }

  /** Describes creation of a user-owned account. */
  public record CreateAccountCommand(
      UUID userId,
      String name,
      AccountType type,
      Currency currency,
      String icon,
      String color,
      BigDecimal startingBalance,
      AccountProvider provider) {

    public CreateAccountCommand(
        UUID userId,
        String name,
        AccountType type,
        Currency currency,
        String icon,
        String color,
        BigDecimal startingBalance) {
      this(userId, name, type, currency, icon, color, startingBalance, null);
    }
  }

  /** Describes mutable account fields and an optional starting-balance target. */
  public record UpdateAccountCommand(
      UUID userId,
      UUID accountId,
      String name,
      AccountType type,
      Currency currency,
      String icon,
      String color,
      BigDecimal startingBalance,
      AccountProvider provider,
      boolean providerSpecified) {

    public UpdateAccountCommand(
        UUID userId,
        UUID accountId,
        String name,
        AccountType type,
        Currency currency,
        String icon,
        String color,
        BigDecimal startingBalance,
        AccountProvider provider) {
      this(userId, accountId, name, type, currency, icon, color, startingBalance, provider, false);
    }

    public UpdateAccountCommand(
        UUID userId,
        UUID accountId,
        String name,
        AccountType type,
        Currency currency,
        String icon,
        String color,
        BigDecimal startingBalance) {
      this(userId, accountId, name, type, currency, icon, color, startingBalance, null, false);
    }
  }

  /** Describes a request to reconcile one account to a target balance. */
  public record AdjustBalanceCommand(
      UUID userId, UUID accountId, BigDecimal targetBalance, String note) {}

  /** Identifies the account whose derived balance snapshot must be rebuilt. */
  public record RecalculateBalanceCommand(UUID accountId) {}

  /** Identifies an owned account to archive. */
  public record ArchiveAccountCommand(UUID userId, UUID accountId) {}

  /** Identifies an owned account to unarchive. */
  public record UnarchiveAccountCommand(UUID userId, UUID accountId) {}

  /** Identifies an owned account to delete. */
  public record DeleteAccountCommand(UUID userId, UUID accountId) {}

  /** Requests post-commit cleanup of raw source documents for a permanently deleted account. */
  public record AccountSourceCleanupRequested(UUID cleanupId, UUID userId, UUID accountId) {}
}
