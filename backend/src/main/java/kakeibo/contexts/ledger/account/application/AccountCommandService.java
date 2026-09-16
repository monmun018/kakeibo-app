package kakeibo.contexts.ledger.account.application;

import com.github.f4b6a3.uuid.UuidCreator;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;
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
import kakeibo.sharedkernel.application.ConflictException;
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
  private final AccountDeletionFactsProvider deletionFacts;
  private final AccountDeletionOperationRepository deletionOperations;
  private final AccountDeletionBackupVerifier backupVerifier;

  /** Creates the account mutation boundary with default cleanup coordination. */
  public AccountCommandService(
      IdentityUserDirectory users,
      AccountRepository accounts,
      AccountUsage accountUsage,
      TransactionCommands transactionCommands,
      TransactionQueryRepository transactionQueries,
      AccountSourceCleanupRepository sourceCleanups,
      ApplicationEventPublisher events) {
    this(
        users,
        accounts,
        accountUsage,
        transactionCommands,
        transactionQueries,
        sourceCleanups,
        events,
        null,
        null);
  }

  /**
   * Creates the account mutation boundary with the full dependencies needed for ownership, balance
   * effects, durable cleanup coordination, and safe account deletion.
   */
  public AccountCommandService(
      IdentityUserDirectory users,
      AccountRepository accounts,
      AccountUsage accountUsage,
      TransactionCommands transactionCommands,
      TransactionQueryRepository transactionQueries,
      AccountSourceCleanupRepository sourceCleanups,
      ApplicationEventPublisher events,
      AccountDeletionFactsProvider deletionFacts,
      AccountDeletionOperationRepository deletionOperations) {
    this(
        users,
        accounts,
        accountUsage,
        transactionCommands,
        transactionQueries,
        sourceCleanups,
        events,
        deletionFacts,
        deletionOperations,
        null);
  }

  /** Wires safe deletion to the backup ownership and snapshot verification boundary. */
  @org.springframework.beans.factory.annotation.Autowired
  public AccountCommandService(
      IdentityUserDirectory users,
      AccountRepository accounts,
      AccountUsage accountUsage,
      TransactionCommands transactionCommands,
      TransactionQueryRepository transactionQueries,
      AccountSourceCleanupRepository sourceCleanups,
      ApplicationEventPublisher events,
      AccountDeletionFactsProvider deletionFacts,
      AccountDeletionOperationRepository deletionOperations,
      AccountDeletionBackupVerifier backupVerifier) {
    this.backupVerifier = backupVerifier;
    this.users = users;
    this.accounts = accounts;
    this.accountUsage = accountUsage;
    this.transactionCommands = transactionCommands;
    this.transactionQueries = transactionQueries;
    this.sourceCleanups = sourceCleanups;
    this.events = events;
    this.deletionFacts = deletionFacts;
    this.deletionOperations = deletionOperations;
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
    accounts.lockAccountsForUpdate(command.userId(), List.of(command.accountId()));
    WalletAccount current = accounts.requireOwned(command.userId(), command.accountId());
    if (current.isArchived() && command.startingBalance() != null) {
      throw new AccountArchivedException(current.id());
    }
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
    accounts.lockAccountsForUpdate(command.userId(), List.of(command.accountId()));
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
    accounts.lockAccountsForUpdate(command.userId(), List.of(command.accountId()));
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
    accounts.lockAccountsForUpdate(command.userId(), List.of(command.accountId()));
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
    accounts.lockAccountsForUpdate(command.userId(), List.of(command.accountId()));
    Set<UUID> sourceNamespaces =
        accountUsage.findOriginAccountIds(command.userId(), command.accountId());
    events.publishEvent(
        new AccountTransactionsPurging(
            command.userId(), command.accountId(), false, false, OffsetDateTime.now()));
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

    scheduleRetainedSourceCleanup(command.userId(), command.accountId(), sourceNamespaces);
    // Step 5: Publish event for durable post-commit cleanup of raw source documents
    events.publishEvent(
        new AccountSourceCleanupRequested(cleanup.id(), command.userId(), command.accountId()));
  }

  /**
   * Safely deletes a user-owned account under the requested transfer policy, locking all affected
   * accounts to prevent concurrent balance or transaction drift, recording an idempotent operation
   * receipt, and dispatching report rebuild events for all affected historical calendar months.
   *
   * @param command the safe deletion parameters including policy, revision, and confirmation
   * @return the executed deletion operation receipt
   */
  @Transactional
  public AccountDeletionOperationResult deleteAccountWithPolicy(
      DeleteAccountWithPolicyCommand command) {
    if (command.idempotencyKey() == null
        || command.idempotencyKey().isBlank()
        || command.idempotencyKey().trim().length() > 128) {
      throw new IllegalArgumentException(
          "A nonempty idempotency key of at most 128 characters is required");
    }
    // Step 1: Compute request hash and check idempotency before requiring account existence
    String requestHash = computeRequestHash(command);
    if (command.idempotencyKey() != null && !command.idempotencyKey().isBlank()) {
      var existingReceipt =
          deletionOperations.findByUserIdAndIdempotencyKey(
              command.userId(), command.idempotencyKey().trim());
      if (existingReceipt.isPresent()) {
        var receipt = existingReceipt.get();
        if (receipt.requestHash().equals(requestHash)) {
          return receipt.result();
        }
        throw new ConflictException(
            "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD: Idempotency key '"
                + command.idempotencyKey()
                + "' has already been used with different parameters");
      }
    }

    // Step 2: Lock affected accounts (target + counterparts) in deterministic UUID order
    Set<UUID> counterpartIds =
        accountUsage.findCounterpartAccountIds(command.userId(), command.accountId());
    Set<UUID> accountIdsToLock = new HashSet<>();
    accountIdsToLock.add(command.accountId());
    accountIdsToLock.addAll(counterpartIds);
    accounts.lockAccountsForUpdate(command.userId(), new ArrayList<>(accountIdsToLock));

    // Step 3: Require owned account and verify confirmation name
    WalletAccount target = accounts.requireOwned(command.userId(), command.accountId());
    if (command.confirmationAccountName() == null
        || !command.confirmationAccountName().trim().equals(target.name().trim())) {
      throw new IllegalArgumentException(
          "Confirmation account name does not match target account name");
    }

    // Step 4: Recalculate deletion facts and verify concurrency preview revision
    AccountDeletionFacts freshFacts = deletionFacts.getFacts(command.userId(), command.accountId());
    String freshRevision =
        AccountDeletionPreview.calculateRevision(
            target.id(),
            target.currentBalance(),
            freshFacts.activeTransactionsCount(),
            freshFacts.softDeletedTransactionsCount(),
            target.updatedAt(),
            freshFacts.latestTransactionUpdatedAt(),
            freshFacts.stateRevision());
    if (command.previewRevision() == null || !command.previewRevision().equals(freshRevision)) {
      throw new ConflictException(
          "PREVIEW_REVISION_MISMATCH: Account data changed since preview was generated. Please refresh preview.");
    }

    // Step 5: Validate policy against active transfers presence
    String policy =
        command.transferPolicy() != null ? command.transferPolicy().toUpperCase().trim() : "NONE";
    if (freshFacts.transfersCount() > 0) {
      if (!"PRESERVE_COUNTERPART".equals(policy) && !"DELETE_RELATED".equals(policy)) {
        throw new IllegalArgumentException(
            "Invalid transfer policy for account with active transfers: "
                + command.transferPolicy());
      }
    } else {
      policy = "NONE";
    }

    // Validate the explicit backup decision before any destructive work.
    boolean acknowledged = Boolean.TRUE.equals(command.backupAcknowledged());
    boolean skipped = Boolean.TRUE.equals(command.backupSkipped());
    if (acknowledged == skipped || (skipped && command.backupJobId() != null)) {
      throw new IllegalArgumentException(
          "Choose exactly one backup acknowledgement or skip decision");
    }
    if (acknowledged) {
      if (command.backupJobId() == null || backupVerifier == null) {
        throw new IllegalArgumentException("A completed backup job is required");
      }
      backupVerifier.requireUsableBackup(
          command.userId(), target.id(), command.backupJobId(), OffsetDateTime.now());
    }

    Set<UUID> sourceNamespaces = accountUsage.findOriginAccountIds(command.userId(), target.id());
    events.publishEvent(
        new AccountTransactionsPurging(
            command.userId(),
            target.id(),
            true,
            "DELETE_RELATED".equals(policy),
            OffsetDateTime.now()));
    // Step 6: Purge soft-deleted transactions of the target account (without balance reversal)
    long purgedSoftDeletedCount =
        accountUsage.purgeSoftDeletedTransactions(command.userId(), target.id());

    // Step 7: Process active transfers under chosen policy and purge direct transactions
    UUID operationId =
        command.operationId() != null ? command.operationId() : UuidCreator.getTimeOrderedEpoch();
    OffsetDateTime now = OffsetDateTime.now();
    var outcome =
        accountUsage.processSafeDeletionTransactions(
            command.userId(), target.id(), target.name(), policy, operationId, now);
    long totalPurgedCount = purgedSoftDeletedCount + outcome.purgedDirectTransactionsCount();

    // Step 8: Record pending account source document cleanup before account deletion
    AccountSourceCleanup cleanup = AccountSourceCleanup.pending(command.userId(), target.id());
    sourceCleanups.save(cleanup);

    // Step 9: Delete target account (triggers ON DELETE SET NULL / CASCADE)
    accounts.deleteOwned(command.userId(), target.id());

    // Step 10: Persist executed operation receipt for idempotency and status recovery
    AccountDeletionOperationResult result =
        new AccountDeletionOperationResult(
            operationId,
            target.id(),
            policy,
            outcome.convertedTransfersCount(),
            outcome.deletedTransfersCount(),
            totalPurgedCount,
            outcome.affectedCounterpartAccountIds(),
            now);
    OffsetDateTime backupAckAt = Boolean.TRUE.equals(command.backupAcknowledged()) ? now : null;
    OffsetDateTime backupSkipAt = Boolean.TRUE.equals(command.backupSkipped()) ? now : null;
    String finalIdempotencyKey =
        (command.idempotencyKey() != null && !command.idempotencyKey().isBlank())
            ? command.idempotencyKey().trim()
            : "del-" + operationId;
    deletionOperations.save(
        operationId,
        command.userId(),
        target.id(),
        finalIdempotencyKey,
        requestHash,
        command.previewRevision(),
        policy,
        command.backupJobId(),
        backupAckAt,
        backupSkipAt,
        result);

    scheduleRetainedSourceCleanup(command.userId(), target.id(), sourceNamespaces);
    // Step 11: Publish post-commit source cleanup and transactional report rebuild events
    events.publishEvent(
        new AccountSourceCleanupRequested(cleanup.id(), command.userId(), target.id()));
    events.publishEvent(
        new AccountDeletedReportRebuildEvent(
            command.userId(), target.id(), outcome.affectedMonths()));

    return result;
  }

  /**
   * Computes a SHA-256 digest of the deletion request parameters to detect payload drift on
   * idempotent replays.
   */
  private static String computeRequestHash(DeleteAccountWithPolicyCommand command) {
    String raw =
        command.accountId()
            + "|"
            + command.transferPolicy()
            + "|"
            + command.previewRevision()
            + "|"
            + (command.confirmationAccountName() != null
                ? command.confirmationAccountName().trim()
                : "")
            + "|"
            + command.backupJobId()
            + "|"
            + command.backupAcknowledged()
            + "|"
            + command.backupSkipped()
            + (command.operationId() == null ? "" : "|" + command.operationId());
    try {
      MessageDigest digest = MessageDigest.getInstance("SHA-256");
      byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 algorithm not available", e);
    }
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

  /**
   * Requeues namespaces retained by an earlier deletion once their surviving records are purged.
   */
  private void scheduleRetainedSourceCleanup(
      UUID userId, UUID targetId, Set<UUID> sourceNamespaces) {
    for (UUID sourceAccountId : sourceNamespaces) {
      if (targetId.equals(sourceAccountId)) continue;
      AccountSourceCleanup cleanup = AccountSourceCleanup.pending(userId, sourceAccountId);
      sourceCleanups.save(cleanup);
      events.publishEvent(new AccountSourceCleanupRequested(cleanup.id(), userId, sourceAccountId));
    }
  }

  /** Identifies an owned account to delete. */
  public record DeleteAccountCommand(UUID userId, UUID accountId) {}

  /** Requests post-commit cleanup of raw source documents for a permanently deleted account. */
  public record AccountSourceCleanupRequested(UUID cleanupId, UUID userId, UUID accountId) {}
}
