package kakeibo.contexts.ledger.account.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.domain.AccountRepository;
import kakeibo.contexts.ledger.account.domain.AccountType;
import kakeibo.contexts.ledger.account.domain.WalletAccount;
import kakeibo.sharedkernel.domain.Currency;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Provides read-only access to user-owned account projections. */
@Service
public class AccountQueryService {

    private static final String DEFAULT_ICON = "wallet";
    private static final String DEFAULT_COLOR = "#0ea5e9";

    private final AccountRepository accounts;
    private final AccountDeletionFactsProvider deletionFacts;
    private final AccountDeletionOperationRepository deletionOperations;

    /**
     * Creates a minimal query boundary without deletion-query dependencies ({@code deletionFacts}
     * and {@code deletionOperations} are {@code null}); callers invoking {@link
     * #getDeletionPreview(UUID, UUID)} must use a constructor supplying a non-null {@link
     * AccountDeletionFactsProvider}.
     */
    public AccountQueryService(AccountRepository accounts) {
        this(accounts, null, null);
    }

    /** Creates the account query boundary with repository and deletion facts provider. */
    public AccountQueryService(
            AccountRepository accounts, AccountDeletionFactsProvider deletionFacts) {
        this(accounts, deletionFacts, null);
    }

    /** Creates the account query boundary with all query ports. */
    @org.springframework.beans.factory.annotation.Autowired
    public AccountQueryService(
            AccountRepository accounts,
            AccountDeletionFactsProvider deletionFacts,
            AccountDeletionOperationRepository deletionOperations) {
        this.accounts = accounts;
        this.deletionFacts = deletionFacts;
        this.deletionOperations = deletionOperations;
    }

    /**
     * Retrieves an executed deletion operation receipt by operation ID and user ownership.
     *
     * @param userId user identifier owning the account
     * @param operationId operation identifier to look up
     * @return the deletion operation receipt
     */
    @Transactional(readOnly = true)
    public AccountDeletionOperationResult getDeletionOperation(UUID userId, UUID operationId) {
        if (deletionOperations == null) {
            throw new kakeibo.sharedkernel.application.NotFoundException("Deletion operation not found");
        }
        return deletionOperations
                .findByIdAndUserId(operationId, userId)
                .orElseThrow(
                        () ->
                                new kakeibo.sharedkernel.application.NotFoundException(
                                        "Deletion operation not found"));
    }

    /** Returns account projections belonging to the queried user filtered by status. */
    @Transactional(readOnly = true)
    public List<AccountResult> listByUser(ListAccountsQuery query) {
        String status = query.status();
        List<WalletAccount> walletAccounts =
                (status == null || "all".equalsIgnoreCase(status))
                        ? accounts.findByUserId(query.userId())
                        : accounts.findByUserIdAndStatus(query.userId(), status);
        return walletAccounts.stream().map(AccountQueryService::toResult).toList();
    }

    /**
     * Resolves a single owned account projection or raises Ledger's not-found contract when absent
     * or owned by another user.
     */
    @Transactional(readOnly = true)
    public AccountResult getOwned(UUID userId, UUID accountId) {
        return toResult(accounts.requireOwned(userId, accountId));
    }

    /**
     * Computes a safe deletion preview for an account, analyzing counterpart transfer impacts,
     * dependent rule/session counts, and generating a concurrent mutation revision.
     *
     * @param userId user identifier owning the account
     * @param accountId account identifier targeted for deletion
     * @return detailed deletion preview analysis
     */
    @Transactional(readOnly = true)
    public AccountDeletionPreview getDeletionPreview(UUID userId, UUID accountId) {
        // Step 1: Require owned account aggregate
        WalletAccount target = accounts.requireOwned(userId, accountId);

        // Step 2: Retrieve aggregated transaction, rule, and session deletion facts
        AccountDeletionFacts facts = deletionFacts.getFacts(userId, accountId);

        // Step 3: Analyze affected counterpart wallets and simulate counterpart balance deltas
        List<AccountDeletionPreview.AffectedWalletSummary> affectedWallets = new ArrayList<>();
        if (facts.counterpartTransfers() != null) {
            for (AccountDeletionFacts.CounterpartTransferFact tf : facts.counterpartTransfers()) {
                Optional<WalletAccount> counterpartOpt =
                        accounts.findOwned(userId, tf.counterpartAccountId());
                if (counterpartOpt.isPresent()) {
                    WalletAccount counterpart = counterpartOpt.get();
                    BigDecimal currentBalance = counterpart.currentBalance();
                    // Under PRESERVE_COUNTERPART: transfer delta is preserved as income/expense, so balance
                    // remains identical
                    BigDecimal preserveSimulated = currentBalance;
                    // Under DELETE_RELATED: outgoing transfers (A->B) were additions to B (reversed by
                    // subtraction),
                    // incoming transfers (B->A) were subtractions from B (reversed by addition)
                    BigDecimal deleteRelatedSimulated =
                            currentBalance.subtract(tf.outgoingAmount()).add(tf.incomingAmount());

                    affectedWallets.add(
                            new AccountDeletionPreview.AffectedWalletSummary(
                                    counterpart.id(),
                                    counterpart.name(),
                                    counterpart.currency(),
                                    currentBalance,
                                    tf.outgoingCount(),
                                    tf.incomingCount(),
                                    preserveSimulated,
                                    deleteRelatedSimulated,
                                    counterpart.isArchived()));
                }
            }
        }

        // Step 4: Determine eligible deletion policies based on transfer presence
        List<String> eligiblePolicies =
                facts.transfersCount() > 0
                        ? List.of("PRESERVE_COUNTERPART", "DELETE_RELATED")
                        : List.of("NONE");

        // Step 5: Generate deterministic SHA-256 preview revision to guard against concurrent mutations
        String previewRevision =
                AccountDeletionPreview.calculateRevision(
                        target.id(),
                        target.currentBalance(),
                        facts.activeTransactionsCount(),
                        facts.softDeletedTransactionsCount(),
                        target.updatedAt(),
                        facts.latestTransactionUpdatedAt(),
                        facts.stateRevision());

        // Step 6: Assemble preview projection (blockers list is empty if account exists and is owned)
        List<String> blockers = List.of();

        return new AccountDeletionPreview(
                target.id(),
                target.name(),
                target.currency(),
                target.currentBalance(),
                facts.activeTransactionsCount(),
                facts.softDeletedTransactionsCount(),
                facts.directTransactionsCount(),
                facts.transfersCount(),
                facts.bankImportRulesCount(),
                facts.csvImportSessionsCount(),
                affectedWallets,
                previewRevision,
                eligiblePolicies,
                blockers);
    }

    /**
     * Applies default fallback styling and projects a WalletAccount domain aggregate to
     * AccountResult.
     */
    static AccountResult toResult(WalletAccount walletAccount) {
        String icon =
                walletAccount.icon() != null && !walletAccount.icon().isBlank()
                        ? walletAccount.icon()
                        : DEFAULT_ICON;
        String color =
                walletAccount.color() != null && !walletAccount.color().isBlank()
                        ? walletAccount.color()
                        : DEFAULT_COLOR;
        return new AccountResult(
                walletAccount.id(),
                walletAccount.userId(),
                walletAccount.name(),
                walletAccount.type(),
                walletAccount.currency(),
                icon,
                color,
                walletAccount.startingBalance(),
                walletAccount.startingBalanceAt(),
                walletAccount.currentBalance(),
                walletAccount.createdAt(),
                walletAccount.updatedAt(),
                walletAccount.provider(),
                walletAccount.archivedAt());
    }

    /** Identifies the user whose accounts are requested, with optional status filter. */
    public record ListAccountsQuery(UUID userId, String status) {
        /** Creates a query that defaults {@code status} to {@code "all"}. */
        public ListAccountsQuery(UUID userId) {
            this(userId, "all");
        }
    }

    /** Carries the immutable account read view shape exposed to API and reporting callers. */
    public record AccountResult(
            UUID id,
            UUID userId,
            String name,
            AccountType type,
            Currency currency,
            String icon,
            String color,
            BigDecimal startingBalance,
            LocalDate startingBalanceAt,
            BigDecimal currentBalance,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            AccountProvider provider,
            OffsetDateTime archivedAt) {

        /** Creates an unarchived account result with {@code archivedAt} set to {@code null}. */
        public AccountResult(
                UUID id,
                UUID userId,
                String name,
                AccountType type,
                Currency currency,
                String icon,
                String color,
                BigDecimal startingBalance,
                LocalDate startingBalanceAt,
                BigDecimal currentBalance,
                OffsetDateTime createdAt,
                OffsetDateTime updatedAt,
                AccountProvider provider) {
            this(
                    id,
                    userId,
                    name,
                    type,
                    currency,
                    icon,
                    color,
                    startingBalance,
                    startingBalanceAt,
                    currentBalance,
                    createdAt,
                    updatedAt,
                    provider,
                    null);
        }

        /** Creates an account result with optional {@code provider} and {@code archivedAt} set to {@code null}. */
        public AccountResult(
                UUID id,
                UUID userId,
                String name,
                AccountType type,
                Currency currency,
                String icon,
                String color,
                BigDecimal startingBalance,
                LocalDate startingBalanceAt,
                BigDecimal currentBalance,
                OffsetDateTime createdAt,
                OffsetDateTime updatedAt) {
            this(
                    id,
                    userId,
                    name,
                    type,
                    currency,
                    icon,
                    color,
                    startingBalance,
                    startingBalanceAt,
                    currentBalance,
                    createdAt,
                    updatedAt,
                    null,
                    null);
        }

        public Short providerCode() {
            return provider != null ? provider.code() : null;
        }
    }
}
