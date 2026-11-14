package kakeibo.contexts.ledger.account.application;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.ledger.account.application.AccountCommandService.AccountSourceCleanupRequested;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanup;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupRepository;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.ConflictException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates policy-based safe account deletion, including preview revision verification,
 * deterministic multi-account locking, idempotent operation receipts, and post-deletion cleanup
 * and report rebuild events.
 */
@Service
public class AccountDeletionCommandService {

    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 128;

    private final AccountRepository accounts;
    private final AccountUsage accountUsage;
    private final AccountSourceCleanupRepository sourceCleanups;
    private final ApplicationEventPublisher events;
    private final AccountDeletionFactsProvider deletionFacts;
    private final AccountDeletionOperationRepository deletionOperations;
    private final AccountDeletionBackupVerifier backupVerifier;

    /** Creates the safe deletion boundary without an optional backup verifier. */
    public AccountDeletionCommandService(
            AccountRepository accounts,
            AccountUsage accountUsage,
            AccountSourceCleanupRepository sourceCleanups,
            ApplicationEventPublisher events,
            AccountDeletionFactsProvider deletionFacts,
            AccountDeletionOperationRepository deletionOperations) {
        this(
                accounts,
                accountUsage,
                sourceCleanups,
                events,
                deletionFacts,
                deletionOperations,
                null);
    }

    /** Wires safe account deletion with backup ownership and snapshot verification. */
    @Autowired
    public AccountDeletionCommandService(
            AccountRepository accounts,
            AccountUsage accountUsage,
            AccountSourceCleanupRepository sourceCleanups,
            ApplicationEventPublisher events,
            AccountDeletionFactsProvider deletionFacts,
            AccountDeletionOperationRepository deletionOperations,
            AccountDeletionBackupVerifier backupVerifier) {
        this.accounts = accounts;
        this.accountUsage = accountUsage;
        this.sourceCleanups = sourceCleanups;
        this.events = events;
        this.deletionFacts = deletionFacts;
        this.deletionOperations = deletionOperations;
        this.backupVerifier = backupVerifier;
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
        String idempotencyKey = requireValidIdempotencyKey(command.idempotencyKey());

        // Step 1: Compute request hash and return cached receipt on idempotent replay
        String requestHash = computeRequestHash(command);
        AccountDeletionOperationResult replay =
                findIdempotentReceipt(command.userId(), idempotencyKey, requestHash);
        if (replay != null) {
            return replay;
        }

        // Step 2: Lock target and counterpart accounts in deterministic UUID order
        lockTargetAndCounterpartAccounts(command.userId(), command.accountId());

        // Step 3: Validate ownership, confirmation name, preview revision, policy, and backup
        WalletAccount target = accounts.requireOwned(command.userId(), command.accountId());
        assertConfirmationNameMatches(command.confirmationAccountName(), target);
        AccountDeletionFacts freshFacts = deletionFacts.getFacts(command.userId(), command.accountId());
        assertPreviewRevisionMatches(target, freshFacts, command.previewRevision());
        String policy = resolveValidatedPolicy(command.transferPolicy(), freshFacts);
        validateBackupDecision(command, target.id());

        // Step 4: Purge target transactions, record pending cleanup, and delete account
        Set<UUID> sourceNamespaces = accountUsage.findOriginAccountIds(command.userId(), target.id());
        events.publishEvent(
                new AccountTransactionsPurging(
                        command.userId(),
                        target.id(),
                        true,
                        "DELETE_RELATED".equals(policy),
                        OffsetDateTime.now()));
        long purgedSoftDeletedCount =
                accountUsage.purgeSoftDeletedTransactions(command.userId(), target.id());

        UUID operationId =
                command.operationId() != null ? command.operationId() : UuidGenerator.nextUuid();
        OffsetDateTime now = OffsetDateTime.now();
        var outcome =
                accountUsage.processSafeDeletionTransactions(
                        command.userId(), target.id(), target.name(), policy, operationId, now);
        long totalPurgedCount = purgedSoftDeletedCount + outcome.purgedDirectTransactionsCount();

        AccountSourceCleanup cleanup = AccountSourceCleanup.pending(command.userId(), target.id());
        sourceCleanups.save(cleanup);
        accounts.deleteOwned(command.userId(), target.id());

        // Step 5: Persist idempotency receipt and publish post-deletion cleanup/rebuild events
        AccountDeletionOperationResult result =
                persistDeletionReceipt(
                        command, target.id(), policy, operationId, requestHash, outcome, totalPurgedCount, now);
        publishSafeDeletionEvents(command.userId(), target.id(), cleanup.id(), sourceNamespaces, outcome);
        return result;
    }

    private String requireValidIdempotencyKey(String idempotencyKey) {
        if (idempotencyKey == null
                || idempotencyKey.isBlank()
                || idempotencyKey.trim().length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new IllegalArgumentException(
                    "A nonempty idempotency key of at most 128 characters is required");
        }
        return idempotencyKey.trim();
    }

    private AccountDeletionOperationResult findIdempotentReceipt(
            UUID userId, String trimmedKey, String requestHash) {
        var existingReceipt = deletionOperations.findByUserIdAndIdempotencyKey(userId, trimmedKey);
        if (existingReceipt.isEmpty()) {
            return null;
        }
        var receipt = existingReceipt.get();
        if (receipt.requestHash().equals(requestHash)) {
            return receipt.result();
        }
        throw new ConflictException(
                "IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD: Idempotency key '"
                        + trimmedKey
                        + "' has already been used with different parameters");
    }

    private void lockTargetAndCounterpartAccounts(UUID userId, UUID accountId) {
        Set<UUID> counterpartIds = accountUsage.findCounterpartAccountIds(userId, accountId);
        Set<UUID> accountIdsToLock = new HashSet<>();
        accountIdsToLock.add(accountId);
        accountIdsToLock.addAll(counterpartIds);
        accounts.lockAccountsForUpdate(userId, new ArrayList<>(accountIdsToLock));
    }

    private void assertConfirmationNameMatches(String confirmationName, WalletAccount target) {
        if (confirmationName == null || !confirmationName.trim().equals(target.name().trim())) {
            throw new IllegalArgumentException(
                    "Confirmation account name does not match target account name");
        }
    }

    private void assertPreviewRevisionMatches(
            WalletAccount target, AccountDeletionFacts freshFacts, String previewRevision) {
        String freshRevision =
                AccountDeletionPreview.calculateRevision(
                        target.id(),
                        target.currentBalance(),
                        freshFacts.activeTransactionsCount(),
                        freshFacts.softDeletedTransactionsCount(),
                        target.updatedAt(),
                        freshFacts.latestTransactionUpdatedAt(),
                        freshFacts.stateRevision());
        if (previewRevision == null || !previewRevision.equals(freshRevision)) {
            throw new ConflictException(
                    "PREVIEW_REVISION_MISMATCH: Account data changed since preview was generated. Please refresh preview.");
        }
    }

    private String resolveValidatedPolicy(String rawPolicy, AccountDeletionFacts freshFacts) {
        String policy = rawPolicy != null ? rawPolicy.toUpperCase().trim() : "NONE";
        if (freshFacts.transfersCount() <= 0) {
            return "NONE";
        }
        if (!"PRESERVE_COUNTERPART".equals(policy) && !"DELETE_RELATED".equals(policy)) {
            throw new IllegalArgumentException(
                    "Invalid transfer policy for account with active transfers: " + rawPolicy);
        }
        return policy;
    }

    private void validateBackupDecision(DeleteAccountWithPolicyCommand command, UUID targetAccountId) {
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
                    command.userId(), targetAccountId, command.backupJobId(), OffsetDateTime.now());
        }
    }

    private AccountDeletionOperationResult persistDeletionReceipt(
            DeleteAccountWithPolicyCommand command,
            UUID targetAccountId,
            String policy,
            UUID operationId,
            String requestHash,
            AccountUsage.SafeDeletionTransactionOutcome outcome,
            long totalPurgedCount,
            OffsetDateTime now) {
        AccountDeletionOperationResult result =
                new AccountDeletionOperationResult(
                        operationId,
                        targetAccountId,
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
                targetAccountId,
                finalIdempotencyKey,
                requestHash,
                command.previewRevision(),
                policy,
                command.backupJobId(),
                backupAckAt,
                backupSkipAt,
                result);
        return result;
    }

    private void publishSafeDeletionEvents(
            UUID userId,
            UUID targetAccountId,
            UUID cleanupId,
            Set<UUID> sourceNamespaces,
            AccountUsage.SafeDeletionTransactionOutcome outcome) {
        scheduleRetainedSourceCleanup(userId, targetAccountId, sourceNamespaces);
        events.publishEvent(new AccountSourceCleanupRequested(cleanupId, userId, targetAccountId));
        events.publishEvent(
                new AccountDeletedReportRebuildEvent(
                        userId, targetAccountId, outcome.affectedMonths()));
    }

    /**
     * Requeues namespaces retained by an earlier deletion once their surviving records are purged.
     */
    private void scheduleRetainedSourceCleanup(
            UUID userId, UUID targetId, Set<UUID> sourceNamespaces) {
        for (UUID sourceAccountId : sourceNamespaces) {
            if (targetId.equals(sourceAccountId)) {
                continue;
            }
            AccountSourceCleanup cleanup = AccountSourceCleanup.pending(userId, sourceAccountId);
            sourceCleanups.save(cleanup);
            events.publishEvent(new AccountSourceCleanupRequested(cleanup.id(), userId, sourceAccountId));
        }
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
}
