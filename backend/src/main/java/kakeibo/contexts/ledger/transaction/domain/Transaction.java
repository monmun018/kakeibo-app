package kakeibo.contexts.ledger.transaction.domain;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Objects;
import java.util.UUID;
import kakeibo.sharedkernel.domain.CategoryType;
import kakeibo.sharedkernel.domain.Currency;

/** Owns the write-side state and balance invariants of one Ledger transaction. */
public final class Transaction {

    /** Stable outcomes when reviewing resolved facts for a single-account Ledger entry. */
    public enum EntryReviewDecision {
        ACCEPTED,
        CURRENCY_MISMATCH,
        CATEGORY_MISMATCH
    }

    private static final int MAX_COUNTERPARTY_LENGTH = 255;
    private static final int MAX_NOTE_LENGTH = 500;

    private final UUID id;
    private final UUID userId;
    private final UUID accountId;
    private final UUID toAccountId;
    private final UUID categoryId;
    private final TransactionType type;
    private final Money money;
    private final LocalDate transactionDate;
    private final String counterpartyName;
    private final String note;
    private final PostingStatus postingStatus;
    private final boolean userEdited;
    private final String idempotencyKey;
    private final OffsetDateTime createdAt;
    private final OffsetDateTime updatedAt;
    private final OffsetDateTime deletedAt;
    private final String originKind;
    private final UUID originAccountId;
    private final String originAccountName;
    private final String originTransferDirection;
    private final UUID originOperationId;
    private final OffsetDateTime originConvertedAt;

    /**
     * Creates normalized aggregate state after a factory or reconstitution operation has validated
     * all relationship facts that are deliberately not retained by the aggregate.
     */
    private Transaction(
            UUID id,
            UUID userId,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            TransactionType type,
            Money money,
            LocalDate transactionDate,
            String counterpartyName,
            String note,
            PostingStatus postingStatus,
            boolean userEdited,
            String idempotencyKey,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            OffsetDateTime deletedAt) {
        this(
                id,
                userId,
                accountId,
                toAccountId,
                categoryId,
                type,
                money,
                transactionDate,
                counterpartyName,
                note,
                postingStatus,
                userEdited,
                idempotencyKey,
                createdAt,
                updatedAt,
                deletedAt,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /** Creates normalized aggregate state with origin metadata for converted deletion transfers. */
    private Transaction(
            UUID id,
            UUID userId,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            TransactionType type,
            Money money,
            LocalDate transactionDate,
            String counterpartyName,
            String note,
            PostingStatus postingStatus,
            boolean userEdited,
            String idempotencyKey,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            OffsetDateTime deletedAt,
            String originKind,
            UUID originAccountId,
            String originAccountName,
            String originTransferDirection,
            UUID originOperationId,
            OffsetDateTime originConvertedAt) {
        if (id == null || userId == null) {
            throw new IllegalArgumentException("transaction identity is required");
        }
        if (accountId == null) {
            throw new IllegalArgumentException("accountId is required");
        }
        if (type == null) {
            throw new IllegalArgumentException("transaction type is required");
        }
        if (money == null) {
            throw new IllegalArgumentException("money is required");
        }
        if (type != TransactionType.ADJUSTMENT) {
            money.requirePositive();
        }
        if (transactionDate == null) {
            throw new IllegalArgumentException("transaction date is required");
        }
        if (postingStatus == null) {
            throw new IllegalArgumentException("posting status is required");
        }
        if (createdAt == null || updatedAt == null) {
            throw new IllegalArgumentException("transaction timestamps are required");
        }
        validateIntrinsicShape(accountId, toAccountId, categoryId, type);
        this.id = id;
        this.userId = userId;
        this.accountId = accountId;
        this.toAccountId = toAccountId;
        this.categoryId = categoryId;
        this.type = type;
        this.money = money;
        this.transactionDate = transactionDate;
        this.counterpartyName = trim(counterpartyName, MAX_COUNTERPARTY_LENGTH);
        this.note = trim(note, MAX_NOTE_LENGTH);
        this.postingStatus = postingStatus;
        this.userEdited = userEdited;
        this.idempotencyKey = idempotencyKey;
        this.createdAt = createdAt;
        this.updatedAt = updatedAt;
        this.deletedAt = deletedAt;
        this.originKind = originKind == null ? "regular" : originKind;
        this.originAccountId = originAccountId;
        this.originAccountName = originAccountName;
        this.originTransferDirection = originTransferDirection;
        this.originOperationId = originOperationId;
        this.originConvertedAt = originConvertedAt;
    }

    /**
     * Records an income or expense after validating amount, account currency, and category direction.
     */
    public static Transaction recordEntry(
            UUID id,
            UUID userId,
            UUID accountId,
            UUID categoryId,
            CategoryType categoryType,
            TransactionType type,
            Money money,
            Currency accountCurrency,
            LocalDate transactionDate,
            String counterpartyName,
            String note,
            PostingStatus postingStatus,
            boolean userEdited,
            OffsetDateTime now) {
        validateManualEntryType(type);
        Money positiveMoney = requirePositive(money);
        validateResolvedFacts(
                accountId, accountCurrency, null, null, categoryId, categoryType, type, positiveMoney);
        return new Transaction(
                id,
                userId,
                accountId,
                null,
                categoryId,
                type,
                positiveMoney,
                transactionDate,
                counterpartyName,
                note,
                postingStatus,
                userEdited,
                null,
                now,
                now,
                null);
    }

    /**
     * Reviews resolved account and category facts through the same rule used by entry recording,
     * reconstitution, and update operations.
     */
    public static EntryReviewDecision reviewEntry(
            Currency accountCurrency,
            CategoryType categoryType,
            TransactionType type,
            Currency transactionCurrency) {
        if (accountCurrency == null || accountCurrency != transactionCurrency) {
            return EntryReviewDecision.CURRENCY_MISMATCH;
        }
        if ((type == TransactionType.EXPENSE && categoryType == CategoryType.INCOME)
                || (type == TransactionType.INCOME && categoryType == CategoryType.EXPENSE)) {
            return EntryReviewDecision.CATEGORY_MISMATCH;
        }
        return EntryReviewDecision.ACCEPTED;
    }

    /** Records a transfer after validating distinct accounts and one shared transaction currency. */
    public static Transaction recordTransfer(
            UUID id,
            UUID userId,
            UUID fromAccountId,
            Currency fromCurrency,
            UUID toAccountId,
            Currency toCurrency,
            Money money,
            LocalDate transactionDate,
            String note,
            PostingStatus postingStatus,
            OffsetDateTime now) {
        Money positiveMoney = requirePositive(money);
        validateResolvedFacts(
                fromAccountId,
                fromCurrency,
                toAccountId,
                toCurrency,
                null,
                null,
                TransactionType.TRANSFER,
                positiveMoney);
        return new Transaction(
                id,
                userId,
                fromAccountId,
                toAccountId,
                null,
                TransactionType.TRANSFER,
                positiveMoney,
                transactionDate,
                null,
                note,
                postingStatus,
                true,
                null,
                now,
                now,
                null);
    }

    /**
     * Reconstructs persisted state through the same amount, relationship, shape, and text invariants
     * used by command operations. Account currencies and category type must be resolved by the
     * repository from the persisted relationships before calling this method.
     */
    public static Transaction reconstitute(
            UUID id,
            UUID userId,
            UUID accountId,
            Currency accountCurrency,
            UUID toAccountId,
            Currency toAccountCurrency,
            UUID categoryId,
            CategoryType categoryType,
            TransactionType type,
            Money money,
            LocalDate transactionDate,
            String counterpartyName,
            String note,
            PostingStatus postingStatus,
            boolean userEdited,
            String idempotencyKey,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            OffsetDateTime deletedAt) {
        Money positiveMoney = requirePositive(money);
        validateResolvedFacts(
                accountId,
                accountCurrency,
                toAccountId,
                toAccountCurrency,
                categoryId,
                categoryType,
                type,
                positiveMoney);
        return reconstitute(
                id,
                userId,
                accountId,
                accountCurrency,
                toAccountId,
                toAccountCurrency,
                categoryId,
                categoryType,
                type,
                money,
                transactionDate,
                counterpartyName,
                note,
                postingStatus,
                userEdited,
                idempotencyKey,
                createdAt,
                updatedAt,
                deletedAt,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    /**
     * Reconstructs persisted state including origin provenance metadata for converted deletion
     * transfers.
     */
    public static Transaction reconstitute(
            UUID id,
            UUID userId,
            UUID accountId,
            Currency accountCurrency,
            UUID toAccountId,
            Currency toAccountCurrency,
            UUID categoryId,
            CategoryType categoryType,
            TransactionType type,
            Money money,
            LocalDate transactionDate,
            String counterpartyName,
            String note,
            PostingStatus postingStatus,
            boolean userEdited,
            String idempotencyKey,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            OffsetDateTime deletedAt,
            String originKind,
            UUID originAccountId,
            String originAccountName,
            String originTransferDirection,
            UUID originOperationId,
            OffsetDateTime originConvertedAt) {
        Money positiveMoney = requirePositive(money);
        validateResolvedFacts(
                accountId,
                accountCurrency,
                toAccountId,
                toAccountCurrency,
                categoryId,
                categoryType,
                type,
                positiveMoney);
        return new Transaction(
                id,
                userId,
                accountId,
                toAccountId,
                categoryId,
                type,
                positiveMoney,
                transactionDate,
                counterpartyName,
                note,
                postingStatus,
                userEdited,
                idempotencyKey,
                createdAt,
                updatedAt,
                deletedAt,
                originKind,
                originAccountId,
                originAccountName,
                originTransferDirection,
                originOperationId,
                originConvertedAt);
    }

    /**
     * Converts a transfer involving a deleted account into a one-sided regular entry on the
     * counterpart wallet, retaining provenance metadata and leaving the surviving account's net
     * balance impact identical.
     */
    public Transaction convertToDeletionTransfer(
            UUID survivingAccountId,
            Currency survivingAccountCurrency,
            TransactionType convertedType,
            String deletedAccountName,
            String transferDirection,
            UUID operationId,
            OffsetDateTime now) {
        if (this.type != TransactionType.TRANSFER) {
            throw new IllegalStateException(
                    "Only transfer transactions can be converted to deletion transfers");
        }
        return new Transaction(
                this.id,
                this.userId,
                survivingAccountId,
                null,
                null,
                convertedType,
                this.money,
                this.transactionDate,
                this.counterpartyName,
                this.note,
                this.postingStatus,
                this.userEdited,
                this.idempotencyKey,
                this.createdAt,
                now,
                null,
                "account_deletion_transfer",
                this.accountId.equals(survivingAccountId) ? this.toAccountId : this.accountId,
                deletedAccountName,
                transferDirection,
                operationId,
                now);
    }

    /**
     * Applies a validated update while preserving identity, source metadata, and omitted details. The
     * caller supplies resolved relationship facts so every supported type transition and account or
     * currency change is checked inside the aggregate.
     */
    public Transaction update(
            UUID nextAccountId,
            Currency nextAccountCurrency,
            UUID nextToAccountId,
            Currency nextToAccountCurrency,
            UUID nextCategoryId,
            CategoryType nextCategoryType,
            TransactionType nextType,
            BigDecimal nextAmount,
            Currency nextCurrency,
            LocalDate nextTransactionDate,
            String nextNote,
            OffsetDateTime now) {
        if (deletedAt != null) {
            throw new IllegalStateException("Deleted transaction cannot be updated");
        }
        if ("account_deletion_transfer".equals(originKind)
                && (!Objects.equals(accountId, nextAccountId)
                        || nextToAccountId != null
                        || nextCategoryId != null
                        || nextType != type
                        || (nextCurrency != null && nextCurrency != money.currency()))) {
            throw new IllegalArgumentException(
                    "Converted transfer account, type and category are immutable");
        }
        validateUpdateType(nextType);
        Money nextMoney =
                requirePositive(
                        new Money(
                                nextAmount != null ? nextAmount : money.amount(),
                                nextCurrency != null ? nextCurrency : money.currency()));
        validateResolvedFacts(
                nextAccountId,
                nextAccountCurrency,
                nextToAccountId,
                nextToAccountCurrency,
                nextCategoryId,
                nextCategoryType,
                nextType,
                nextMoney);
        return new Transaction(
                id,
                userId,
                nextAccountId,
                nextToAccountId,
                nextCategoryId,
                nextType,
                nextMoney,
                nextTransactionDate != null ? nextTransactionDate : transactionDate,
                counterpartyName,
                nextNote != null ? nextNote : note,
                postingStatus,
                true,
                idempotencyKey,
                createdAt,
                requireNow(now),
                null,
                originKind,
                originAccountId,
                originAccountName,
                originTransferDirection,
                originOperationId,
                originConvertedAt);
    }

    /** Creates a copy of transaction with updated counterparty name. */
    public Transaction withCounterparty(String nextCounterparty) {
        return new Transaction(
                id,
                userId,
                accountId,
                toAccountId,
                categoryId,
                type,
                money,
                transactionDate,
                nextCounterparty,
                note,
                postingStatus,
                userEdited,
                idempotencyKey,
                createdAt,
                updatedAt,
                deletedAt,
                originKind,
                originAccountId,
                originAccountName,
                originTransferDirection,
                originOperationId,
                originConvertedAt);
    }

    /** Soft-deletes an active transaction without changing the recorded business facts. */
    public Transaction delete(OffsetDateTime now) {
        if (deletedAt != null) {
            throw new IllegalStateException("Transaction is already deleted");
        }
        OffsetDateTime deletionTime = requireNow(now);
        return new Transaction(
                id,
                userId,
                accountId,
                toAccountId,
                categoryId,
                type,
                money,
                transactionDate,
                counterpartyName,
                note,
                postingStatus,
                userEdited,
                idempotencyKey,
                createdAt,
                deletionTime,
                deletionTime,
                originKind,
                originAccountId,
                originAccountName,
                originTransferDirection,
                originOperationId,
                originConvertedAt);
    }

    /** Calculates the account deltas produced by the current transaction facts. */
    public BalanceImpact balanceImpact() {
        return switch (type) {
            case OPENING_BALANCE, INCOME -> new BalanceImpact(accountId, money.amount(), null, null);
            case EXPENSE -> new BalanceImpact(accountId, money.amount().negate(), null, null);
            case TRANSFER ->
                new BalanceImpact(accountId, money.amount().negate(), toAccountId, money.amount());
            case ADJUSTMENT -> new BalanceImpact(accountId, money.amount(), null, null);
        };
    }

    public UUID id() {
        return id;
    }

    public UUID userId() {
        return userId;
    }

    public UUID accountId() {
        return accountId;
    }

    public UUID toAccountId() {
        return toAccountId;
    }

    public UUID categoryId() {
        return categoryId;
    }

    public TransactionType type() {
        return type;
    }

    public Money money() {
        return money;
    }

    public LocalDate transactionDate() {
        return transactionDate;
    }

    public String counterpartyName() {
        return counterpartyName;
    }

    public String note() {
        return note;
    }

    public PostingStatus postingStatus() {
        return postingStatus;
    }

    public boolean userEdited() {
        return userEdited;
    }

    public String idempotencyKey() {
        return idempotencyKey;
    }

    public OffsetDateTime createdAt() {
        return createdAt;
    }

    public OffsetDateTime updatedAt() {
        return updatedAt;
    }

    public OffsetDateTime deletedAt() {
        return deletedAt;
    }

    public String originKind() {
        return originKind;
    }

    public UUID originAccountId() {
        return originAccountId;
    }

    public String originAccountName() {
        return originAccountName;
    }

    public String originTransferDirection() {
        return originTransferDirection;
    }

    public UUID originOperationId() {
        return originOperationId;
    }

    public OffsetDateTime originConvertedAt() {
        return originConvertedAt;
    }

    @Override
    public boolean equals(Object candidate) {
        if (this == candidate) {
            return true;
        }
        if (!(candidate instanceof Transaction other)) {
            return false;
        }
        return userEdited == other.userEdited
                && Objects.equals(id, other.id)
                && Objects.equals(userId, other.userId)
                && Objects.equals(accountId, other.accountId)
                && Objects.equals(toAccountId, other.toAccountId)
                && Objects.equals(categoryId, other.categoryId)
                && type == other.type
                && Objects.equals(money, other.money)
                && Objects.equals(transactionDate, other.transactionDate)
                && Objects.equals(counterpartyName, other.counterpartyName)
                && Objects.equals(note, other.note)
                && postingStatus == other.postingStatus
                && Objects.equals(idempotencyKey, other.idempotencyKey)
                && Objects.equals(createdAt, other.createdAt)
                && Objects.equals(updatedAt, other.updatedAt)
                && Objects.equals(deletedAt, other.deletedAt);
    }

    @Override
    public int hashCode() {
        return Objects.hash(
                id,
                userId,
                accountId,
                toAccountId,
                categoryId,
                type,
                money,
                transactionDate,
                counterpartyName,
                note,
                postingStatus,
                userEdited,
                idempotencyKey,
                createdAt,
                updatedAt,
                deletedAt);
    }

    @Override
    public String toString() {
        return "Transaction["
                + "id="
                + id
                + ", userId="
                + userId
                + ", accountId="
                + accountId
                + ", toAccountId="
                + toAccountId
                + ", categoryId="
                + categoryId
                + ", type="
                + type
                + ", money="
                + money
                + ", transactionDate="
                + transactionDate
                + ", counterpartyName="
                + counterpartyName
                + ", note="
                + note
                + ", postingStatus="
                + postingStatus
                + ", userEdited="
                + userEdited
                + ", idempotencyKey="
                + idempotencyKey
                + ", createdAt="
                + createdAt
                + ", updatedAt="
                + updatedAt
                + ", deletedAt="
                + deletedAt
                + ']';
    }

    /** Enforces the positive amount required by record and update operations. */
    private static Money requirePositive(Money money) {
        if (money == null) {
            throw new IllegalArgumentException("money is required");
        }
        return money.requirePositive();
    }

    /** Restricts manual entry creation to the two single-account directions. */
    private static void validateManualEntryType(TransactionType type) {
        if (type == null) {
            throw new IllegalArgumentException("entryType is required");
        }
        if (type != TransactionType.INCOME && type != TransactionType.EXPENSE) {
            throw new IllegalArgumentException("entryType must be INCOME or EXPENSE");
        }
    }

    /** Restricts command updates to the three currently supported transaction shapes. */
    private static void validateUpdateType(TransactionType type) {
        if (type == null
                || (type != TransactionType.INCOME
                        && type != TransactionType.EXPENSE
                        && type != TransactionType.TRANSFER)) {
            throw new IllegalArgumentException("entryType must be INCOME, EXPENSE or TRANSFER");
        }
    }

    /** Enforces that optional category identity and resolved type are supplied as one fact. */
    private static void validateCategoryPair(UUID categoryId, CategoryType categoryType) {
        if ((categoryId == null) != (categoryType == null)) {
            throw new IllegalArgumentException("Category id and type must both be present or absent");
        }
    }

    /** Converts the stable review decision into the aggregate's validation failure contract. */
    private static void requireAccepted(EntryReviewDecision decision) {
        if (decision == EntryReviewDecision.CURRENCY_MISMATCH) {
            throw new IllegalArgumentException("Account currency must match transaction currency");
        }
        if (decision == EntryReviewDecision.CATEGORY_MISMATCH) {
            throw new IllegalArgumentException("Category type mismatch");
        }
    }

    /**
     * Validates account, category, type, and currency facts resolved outside the aggregate without
     * retaining those lookup results as duplicate state.
     */
    private static void validateResolvedFacts(
            UUID accountId,
            Currency accountCurrency,
            UUID toAccountId,
            Currency toAccountCurrency,
            UUID categoryId,
            CategoryType categoryType,
            TransactionType type,
            Money money) {
        if (type == null) {
            throw new IllegalArgumentException("transaction type is required");
        }
        if (money == null) {
            throw new IllegalArgumentException("money is required");
        }
        if (type == TransactionType.TRANSFER) {
            if (categoryId != null || categoryType != null) {
                throw new IllegalArgumentException("Transfer cannot have a category");
            }
            validateTransferAccounts(accountId, toAccountId);
            if (accountCurrency == null
                    || toAccountCurrency == null
                    || accountCurrency != toAccountCurrency
                    || money.currency() != accountCurrency) {
                throw new IllegalArgumentException("Transfer currency must match both accounts");
            }
            return;
        }
        if (toAccountId != null || toAccountCurrency != null) {
            throw new IllegalArgumentException("Only transfers can have a counter account");
        }
        validateCategoryPair(categoryId, categoryType);
        requireAccepted(reviewEntry(accountCurrency, categoryType, type, money.currency()));
    }

    /** Enforces the intrinsic one-account or two-account shape independent of external lookups. */
    private static void validateIntrinsicShape(
            UUID accountId, UUID toAccountId, UUID categoryId, TransactionType type) {
        if (type == TransactionType.TRANSFER) {
            validateTransferAccounts(accountId, toAccountId);
            if (categoryId != null) {
                throw new IllegalArgumentException("Transfer cannot have a category");
            }
        } else if (toAccountId != null) {
            throw new IllegalArgumentException("Only transfers can have a counter account");
        }
    }

    /** Enforces that a transfer has a present counter account distinct from its primary account. */
    private static void validateTransferAccounts(UUID accountId, UUID toAccountId) {
        if (toAccountId == null) {
            throw new IllegalArgumentException("toAccountId is required for transfer");
        }
        if (accountId != null && accountId.equals(toAccountId)) {
            throw new IllegalArgumentException("Transfer accounts must be different");
        }
    }

    /** Rejects a missing transition timestamp before creating new immutable state. */
    private static OffsetDateTime requireNow(OffsetDateTime now) {
        if (now == null) {
            throw new IllegalArgumentException("transaction timestamp is required");
        }
        return now;
    }

    /** Applies the existing trim-and-truncate storage contract to optional transaction text. */
    private static String trim(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength);
    }
}
