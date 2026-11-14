package kakeibo.contexts.ledger.account.application;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.ledger.account.application.AccountDeletionOperationRepository.PersistedOperationReceipt;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanup;
import kakeibo.contexts.ledger.account.domain.AccountSourceCleanupRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.contexts.ledger.transaction.application.TransactionCommands;
import kakeibo.contexts.ledger.transaction.application.TransactionQueryRepository;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import kakeibo.sharedkernel.domain.Currency;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;

@ExtendWith(MockitoExtension.class)
class AccountSafeDeletionTest {

    @Mock private IdentityUserDirectory identityUserDirectory;
    @Mock private AccountRepository accounts;
    @Mock private AccountUsage accountUsage;
    @Mock private TransactionCommands transactionCommands;
    @Mock private TransactionQueryRepository transactionQueries;
    @Mock private AccountSourceCleanupRepository sourceCleanups;
    @Mock private ApplicationEventPublisher events;
    @Mock private AccountDeletionFactsProvider deletionFacts;
    @Mock private AccountDeletionOperationRepository deletionOperations;
    @Mock private AccountDeletionBackupVerifier backupVerifier;

    private AccountCommandService commandService;
    private AccountQueryService queryService;

    private final UUID userId = UUID.randomUUID();
    private final UUID targetAccountId = UUID.randomUUID();
    private final UUID counterpartAccountId = UUID.randomUUID();
    private final OffsetDateTime now = OffsetDateTime.parse("2026-09-05T12:00:00Z");

    @BeforeEach
    void setUp() {
        commandService =
                new AccountCommandService(
                        identityUserDirectory,
                        accounts,
                        accountUsage,
                        transactionCommands,
                        transactionQueries,
                        sourceCleanups,
                        events,
                        deletionFacts,
                        deletionOperations,
                        backupVerifier);

        queryService = new AccountQueryService(accounts, deletionFacts, deletionOperations);
    }

    @Test
    void deletionRequiresAnExplicitBackupDecisionBeforePurging() {
        WalletAccount target = wallet(targetAccountId, "Main Wallet", new BigDecimal("500000"), now);
        when(accounts.requireOwned(userId, targetAccountId)).thenReturn(target);
        AccountDeletionFacts facts = emptyFacts(targetAccountId, now);
        when(deletionFacts.getFacts(userId, targetAccountId)).thenReturn(facts);
        String revision = queryService.getDeletionPreview(userId, targetAccountId).previewRevision();
        var command =
                new DeleteAccountWithPolicyCommand(
                        userId,
                        targetAccountId,
                        "backup-choice",
                        "NONE",
                        revision,
                        "Main Wallet",
                        null,
                        false,
                        false);
        assertThatThrownBy(() -> commandService.deleteAccountWithPolicy(command))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("backup");
        verify(accountUsage, never()).purgeSoftDeletedTransactions(any(), any());
        verify(accounts, never()).deleteOwned(any(), any());
    }

    @Test
    void deletingSurvivingWalletRequeuesTheOriginalSourceNamespace() {
        UUID originalWalletId = UUID.randomUUID();
        WalletAccount target = wallet(targetAccountId, "Main Wallet", new BigDecimal("500000"), now);
        when(accounts.requireOwned(userId, targetAccountId)).thenReturn(target);
        int staleDirectCount = 1;
        int noCount = 0;
        when(deletionFacts.getFacts(userId, targetAccountId))
                .thenReturn(
                        new AccountDeletionFacts(
                                targetAccountId,
                                staleDirectCount,
                                noCount,
                                noCount,
                                noCount,
                                noCount,
                                noCount,
                                List.of(),
                                now));
        when(accountUsage.findOriginAccountIds(userId, targetAccountId))
                .thenReturn(Set.of(originalWalletId));
        when(accountUsage.processSafeDeletionTransactions(any(), any(), any(), any(), any(), any()))
                .thenReturn(new AccountUsage.SafeDeletionTransactionOutcome(0, 0, 1, List.of(), Set.of()));
        String revision = queryService.getDeletionPreview(userId, targetAccountId).previewRevision();
        commandService.deleteAccountWithPolicy(
                new DeleteAccountWithPolicyCommand(
                        userId,
                        targetAccountId,
                        "cleanup-original",
                        "NONE",
                        revision,
                        "Main Wallet",
                        null,
                        false,
                        true));
        verify(sourceCleanups).save(argThat(cleanup -> originalWalletId.equals(cleanup.accountId())));
        verify(events)
                .publishEvent(
                        argThat(
                                (Object event) ->
                                        event instanceof AccountCommandService.AccountSourceCleanupRequested request
                                                && originalWalletId.equals(request.accountId())));
    }

    @Test
    void idempotentReplayReturnsCachedReceiptWithoutReexecuting() {
        String idempotencyKey = "test-idempotency-key-1";
        AccountDeletionOperationResult cachedResult =
                new AccountDeletionOperationResult(
                        UUID.randomUUID(),
                        targetAccountId,
                        "PRESERVE_COUNTERPART",
                        2L,
                        0L,
                        5L,
                        List.of(counterpartAccountId),
                        now);

        DeleteAccountWithPolicyCommand command =
                new DeleteAccountWithPolicyCommand(
                        userId,
                        targetAccountId,
                        idempotencyKey,
                        "PRESERVE_COUNTERPART",
                        "rev-123",
                        "Main Wallet",
                        null,
                        true,
                        false);

        // Compute expected request hash for this command
        String rawHashInput =
                targetAccountId + "|PRESERVE_COUNTERPART|rev-123|Main Wallet|null|true|false";
        String matchingHash = computeExpectedHash(rawHashInput);

        PersistedOperationReceipt receipt =
                new PersistedOperationReceipt(
                        cachedResult.operationId(),
                        userId,
                        targetAccountId,
                        idempotencyKey,
                        matchingHash,
                        "PRESERVE_COUNTERPART",
                        cachedResult);

        when(deletionOperations.findByUserIdAndIdempotencyKey(userId, idempotencyKey))
                .thenReturn(Optional.of(receipt));

        AccountDeletionOperationResult result = commandService.deleteAccountWithPolicy(command);

        assertThat(result).isEqualTo(cachedResult);
        verify(accounts, never()).deleteOwned(any(), any());
        verify(accountUsage, never())
                .processSafeDeletionTransactions(any(), any(), any(), any(), any(), any());
    }

    @Test
    void idempotentReplayWithDifferentPayloadThrowsConflict() {
        String idempotencyKey = "test-idempotency-key-2";
        AccountDeletionOperationResult cachedResult =
                new AccountDeletionOperationResult(
                        UUID.randomUUID(),
                        targetAccountId,
                        "PRESERVE_COUNTERPART",
                        2L,
                        0L,
                        5L,
                        List.of(counterpartAccountId),
                        now);

        DeleteAccountWithPolicyCommand command =
                new DeleteAccountWithPolicyCommand(
                        userId,
                        targetAccountId,
                        idempotencyKey,
                        "DELETE_RELATED", // Different policy!
                        "rev-123",
                        "Main Wallet",
                        null,
                        true,
                        false);

        PersistedOperationReceipt receipt =
                new PersistedOperationReceipt(
                        cachedResult.operationId(),
                        userId,
                        targetAccountId,
                        idempotencyKey,
                        "different-hash-value",
                        "PRESERVE_COUNTERPART",
                        cachedResult);

        when(deletionOperations.findByUserIdAndIdempotencyKey(userId, idempotencyKey))
                .thenReturn(Optional.of(receipt));

        assertThatThrownBy(() -> commandService.deleteAccountWithPolicy(command))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("IDEMPOTENCY_KEY_REUSED_WITH_DIFFERENT_PAYLOAD");

        verify(accounts, never()).deleteOwned(any(), any());
    }

    @Test
    void confirmationNameMismatchThrowsIllegalArgumentException() {
        WalletAccount target = wallet(targetAccountId, "Main Wallet", new BigDecimal("500000"), now);
        when(accountUsage.findCounterpartAccountIds(userId, targetAccountId)).thenReturn(Set.of());
        when(accounts.requireOwned(userId, targetAccountId)).thenReturn(target);

        DeleteAccountWithPolicyCommand command =
                new DeleteAccountWithPolicyCommand(
                        userId,
                        targetAccountId,
                        "key-1",
                        "NONE",
                        "any-rev",
                        "Wrong Name",
                        null,
                        false,
                        true);

        assertThatThrownBy(() -> commandService.deleteAccountWithPolicy(command))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Confirmation account name does not match target account name");

        verify(accounts, never()).deleteOwned(any(), any());
    }

    @Test
    void previewRevisionMismatchThrowsConflict() {
        WalletAccount target = wallet(targetAccountId, "Main Wallet", new BigDecimal("500000"), now);
        when(accountUsage.findCounterpartAccountIds(userId, targetAccountId)).thenReturn(Set.of());
        when(accounts.requireOwned(userId, targetAccountId)).thenReturn(target);

        int directCount = 3;
        int transferCount = 1;
        int expenseCount = 3;
        int zeroCount = 0;
        AccountDeletionFacts facts =
                new AccountDeletionFacts(
                        targetAccountId,
                        directCount,
                        transferCount,
                        expenseCount,
                        zeroCount,
                        zeroCount,
                        zeroCount,
                        List.of(),
                        now.plusMinutes(1));
        when(deletionFacts.getFacts(userId, targetAccountId)).thenReturn(facts);

        DeleteAccountWithPolicyCommand command =
                new DeleteAccountWithPolicyCommand(
                        userId,
                        targetAccountId,
                        "key-1",
                        "NONE",
                        "outdated-revision",
                        "Main Wallet",
                        null,
                        false,
                        true);

        assertThatThrownBy(() -> commandService.deleteAccountWithPolicy(command))
                .isInstanceOf(ConflictException.class)
                .hasMessageContaining("PREVIEW_REVISION_MISMATCH");

        verify(accounts, never()).deleteOwned(any(), any());
    }

    @Test
    void invalidPolicyWithActiveTransfersThrowsIllegalArgumentException() {
        WalletAccount target = wallet(targetAccountId, "Main Wallet", new BigDecimal("500000"), now);
        when(accountUsage.findCounterpartAccountIds(userId, targetAccountId))
                .thenReturn(Set.of(counterpartAccountId));
        when(accounts.requireOwned(userId, targetAccountId)).thenReturn(target);

        int directCount = 4;
        int transferCount = 0;
        int expenseCount = 2;
        int incomeCount = 2;
        int zeroCount = 0;
        AccountDeletionFacts facts =
                new AccountDeletionFacts(
                        targetAccountId,
                        directCount,
                        transferCount,
                        expenseCount,
                        incomeCount,
                        zeroCount,
                        zeroCount,
                        List.of(),
                        now.plusMinutes(1));
        when(deletionFacts.getFacts(userId, targetAccountId)).thenReturn(facts);

        String validRevision =
                AccountDeletionPreview.calculateRevision(
                        target.id(),
                        target.currentBalance(),
                        facts.activeTransactionsCount(),
                        facts.softDeletedTransactionsCount(),
                        target.updatedAt(),
                        facts.latestTransactionUpdatedAt());

        DeleteAccountWithPolicyCommand command =
                new DeleteAccountWithPolicyCommand(
                        userId,
                        targetAccountId,
                        "key-1",
                        "NONE", // Invalid because transfers exist!
                        validRevision,
                        "Main Wallet",
                        null,
                        false,
                        true);

        assertThatThrownBy(() -> commandService.deleteAccountWithPolicy(command))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Invalid transfer policy for account with active transfers");

        verify(accounts, never()).deleteOwned(any(), any());
    }

    @Test
    void safeDeletionWithPreserveCounterpartPolicyExecutesSuccessfully() {
        WalletAccount target = wallet(targetAccountId, "Target Wallet", new BigDecimal("1000000"), now);
        when(accountUsage.findCounterpartAccountIds(userId, targetAccountId))
                .thenReturn(Set.of(counterpartAccountId));
        when(accounts.requireOwned(userId, targetAccountId)).thenReturn(target);

        int directCount = 5;
        int transferCount = 2;
        int expenseCount = 3;
        int incomeCount = 2;
        int recurringCount = 1;
        int importSessionCount = 0;
        AccountDeletionFacts facts =
                new AccountDeletionFacts(
                        targetAccountId,
                        directCount,
                        transferCount,
                        expenseCount,
                        incomeCount,
                        recurringCount,
                        importSessionCount,
                        List.of(),
                        now.plusMinutes(1));
        when(deletionFacts.getFacts(userId, targetAccountId)).thenReturn(facts);

        String validRevision =
                AccountDeletionPreview.calculateRevision(
                        target.id(),
                        target.currentBalance(),
                        facts.activeTransactionsCount(),
                        facts.softDeletedTransactionsCount(),
                        target.updatedAt(),
                        facts.latestTransactionUpdatedAt());

        when(accountUsage.purgeSoftDeletedTransactions(userId, targetAccountId)).thenReturn(2L);

        AccountUsage.SafeDeletionTransactionOutcome outcome =
                new AccountUsage.SafeDeletionTransactionOutcome(
                        2L,
                        0L,
                        3L,
                        List.of(counterpartAccountId),
                        Set.of(YearMonth.of(2026, 8), YearMonth.of(2026, 9)));

        when(accountUsage.processSafeDeletionTransactions(
                        eq(userId),
                        eq(targetAccountId),
                        eq("Target Wallet"),
                        eq("PRESERVE_COUNTERPART"),
                        any(UUID.class),
                        any(OffsetDateTime.class)))
                .thenReturn(outcome);

        UUID backupJobId = UUID.randomUUID();
        DeleteAccountWithPolicyCommand command =
                new DeleteAccountWithPolicyCommand(
                        userId,
                        targetAccountId,
                        "safe-del-key-1",
                        "PRESERVE_COUNTERPART",
                        validRevision,
                        "Target Wallet",
                        backupJobId,
                        true,
                        false);

        AccountDeletionOperationResult result = commandService.deleteAccountWithPolicy(command);

        assertThat(result.accountId()).isEqualTo(targetAccountId);
        assertThat(result.transferPolicy()).isEqualTo("PRESERVE_COUNTERPART");
        assertThat(result.convertedTransfersCount()).isEqualTo(2L);
        assertThat(result.deletedTransfersCount()).isEqualTo(0L);
        // Purged: 2 soft-deleted + 3 direct = 5 total
        assertThat(result.purgedTransactionsCount()).isEqualTo(5L);
        assertThat(result.affectedCounterpartAccountIds()).containsExactly(counterpartAccountId);
        assertThat(result.completedAt()).isNotNull();

        // Verifications
        verify(accounts)
                .lockAccountsForUpdate(
                        eq(userId),
                        argThat(list -> list.contains(targetAccountId) && list.contains(counterpartAccountId)));
        verify(accountUsage).purgeSoftDeletedTransactions(userId, targetAccountId);
        verify(sourceCleanups).save(any(AccountSourceCleanup.class));
        verify(accounts).deleteOwned(userId, targetAccountId);
        verify(deletionOperations)
                .save(
                        eq(result.operationId()),
                        eq(userId),
                        eq(targetAccountId),
                        eq("safe-del-key-1"),
                        any(String.class),
                        eq(validRevision),
                        eq("PRESERVE_COUNTERPART"),
                        eq(backupJobId),
                        any(OffsetDateTime.class),
                        eq(null),
                        eq(result));
        verify(events).publishEvent(any(AccountCommandService.AccountSourceCleanupRequested.class));
        verify(events)
                .publishEvent(
                        argThat(
                                (Object event) -> {
                                    if (event instanceof AccountDeletedReportRebuildEvent rebuildEvent) {
                                        return rebuildEvent.userId().equals(userId)
                                                && rebuildEvent.accountId().equals(targetAccountId)
                                                && rebuildEvent.affectedMonths().contains(YearMonth.of(2026, 8))
                                                && rebuildEvent.affectedMonths().contains(YearMonth.of(2026, 9));
                                    }
                                    return false;
                                }));
    }

    @Test
    void safeDeletionWithDeleteRelatedPolicyExecutesSuccessfully() {
        WalletAccount target = wallet(targetAccountId, "Target Wallet", new BigDecimal("1000000"), now);
        when(accountUsage.findCounterpartAccountIds(userId, targetAccountId))
                .thenReturn(Set.of(counterpartAccountId));
        when(accounts.requireOwned(userId, targetAccountId)).thenReturn(target);

        int directCount = 4;
        int transferCount = 1;
        int expenseCount = 2;
        int incomeCount = 2;
        int zeroCount = 0;
        AccountDeletionFacts facts =
                new AccountDeletionFacts(
                        targetAccountId,
                        directCount,
                        transferCount,
                        expenseCount,
                        incomeCount,
                        zeroCount,
                        zeroCount,
                        List.of(),
                        now.plusMinutes(1));
        when(deletionFacts.getFacts(userId, targetAccountId)).thenReturn(facts);

        String validRevision =
                AccountDeletionPreview.calculateRevision(
                        target.id(),
                        target.currentBalance(),
                        facts.activeTransactionsCount(),
                        facts.softDeletedTransactionsCount(),
                        target.updatedAt(),
                        facts.latestTransactionUpdatedAt());

        when(accountUsage.purgeSoftDeletedTransactions(userId, targetAccountId)).thenReturn(1L);

        AccountUsage.SafeDeletionTransactionOutcome outcome =
                new AccountUsage.SafeDeletionTransactionOutcome(
                        0L, 2L, 2L, List.of(counterpartAccountId), Set.of(YearMonth.of(2026, 9)));

        when(accountUsage.processSafeDeletionTransactions(
                        eq(userId),
                        eq(targetAccountId),
                        eq("Target Wallet"),
                        eq("DELETE_RELATED"),
                        any(UUID.class),
                        any(OffsetDateTime.class)))
                .thenReturn(outcome);

        DeleteAccountWithPolicyCommand command =
                new DeleteAccountWithPolicyCommand(
                        userId,
                        targetAccountId,
                        "del-rel-key",
                        "DELETE_RELATED",
                        validRevision,
                        "Target Wallet",
                        null,
                        false,
                        true);

        AccountDeletionOperationResult result = commandService.deleteAccountWithPolicy(command);

        assertThat(result.transferPolicy()).isEqualTo("DELETE_RELATED");
        assertThat(result.convertedTransfersCount()).isEqualTo(0L);
        assertThat(result.deletedTransfersCount()).isEqualTo(2L);
        // Purged: 1 soft-deleted + 2 direct = 3 total
        assertThat(result.purgedTransactionsCount()).isEqualTo(3L);
        verify(accounts).deleteOwned(userId, targetAccountId);
    }

    @Test
    void getDeletionOperationReturnsReceiptWhenFound() {
        UUID operationId = UUID.randomUUID();
        AccountDeletionOperationResult expected =
                new AccountDeletionOperationResult(
                        operationId,
                        targetAccountId,
                        "PRESERVE_COUNTERPART",
                        1L,
                        0L,
                        2L,
                        List.of(counterpartAccountId),
                        now);

        when(deletionOperations.findByIdAndUserId(operationId, userId))
                .thenReturn(Optional.of(expected));

        AccountDeletionOperationResult actual = queryService.getDeletionOperation(userId, operationId);
        assertThat(actual).isEqualTo(expected);
    }

    @Test
    void getDeletionOperationThrowsNotFoundWhenMissing() {
        UUID operationId = UUID.randomUUID();
        when(deletionOperations.findByIdAndUserId(operationId, userId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> queryService.getDeletionOperation(userId, operationId))
                .isInstanceOf(NotFoundException.class)
                .hasMessageContaining("Deletion operation not found");
    }

    private WalletAccount wallet(
            UUID accountId, String name, BigDecimal balance, OffsetDateTime updatedAt) {
        return new WalletAccount(
                accountId,
                userId,
                name,
                AccountType.BANK,
                Currency.VND,
                "wallet",
                "#0ea5e9",
                balance,
                LocalDate.now(),
                balance,
                now,
                updatedAt,
                null,
                null);
    }

    private AccountDeletionFacts emptyFacts(UUID accountId, OffsetDateTime timestamp) {
        int zeroCount = 0;
        return new AccountDeletionFacts(
                accountId,
                zeroCount,
                zeroCount,
                zeroCount,
                zeroCount,
                zeroCount,
                zeroCount,
                List.of(),
                timestamp);
    }

    private String computeExpectedHash(String raw) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
