package kakeibo.contexts.dataportability.backup.infrastructure;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import kakeibo.contexts.dataportability.backup.domain.BackupManifest;
import kakeibo.contexts.ledger.account.domain.AccountProvider;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountEntity;
import kakeibo.contexts.ledger.account.infrastructure.persistence.AccountJpaRepository;
import kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetEntity;
import kakeibo.contexts.ledger.budget.infrastructure.persistence.BudgetJpaRepository;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryEntity;
import kakeibo.contexts.ledger.category.infrastructure.persistence.CategoryJpaRepository;
import kakeibo.contexts.ledger.transaction.domain.TransactionSource;
import kakeibo.contexts.ledger.transaction.domain.TransactionSourceRepository;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionEntity;
import kakeibo.contexts.ledger.transaction.infrastructure.persistence.TransactionJpaRepository;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Serializes core ledger domain data into a structured JSON ZIP archive with manifest. */
@Component
public class JsonBackupWriter {

    private static final String SCHEMA_VERSION = "2.0";
    private static final String APP_VERSION = "2026.08";

    private final AccountJpaRepository accountRepo;
    private final CategoryJpaRepository categoryRepo;
    private final TransactionJpaRepository transactionRepo;
    private final TransactionSourceRepository transactionSources;
    private final BudgetJpaRepository budgetRepo;
    private final ObjectMapper objectMapper;

    /** Constructs the backup writer with entity repositories and JSON serializer. */
    public JsonBackupWriter(
            AccountJpaRepository accountRepo,
            CategoryJpaRepository categoryRepo,
            TransactionJpaRepository transactionRepo,
            BudgetJpaRepository budgetRepo,
            TransactionSourceRepository transactionSources,
            ObjectMapper objectMapper) {
        this.accountRepo = accountRepo;
        this.categoryRepo = categoryRepo;
        this.transactionRepo = transactionRepo;
        this.budgetRepo = budgetRepo;
        this.transactionSources = transactionSources;
        this.objectMapper = objectMapper;
    }

    /**
     * Generates a complete ZIP backup containing accounts, categories, transactions, budgets, and
     * manifest.
     *
     * @param userId the ID of the user whose data is being backed up
     * @param outputStream the stream to write the ZIP bytes into
     * @return the generated BackupManifest metadata
     * @throws IOException if writing ZIP entries fails
     */
    @org.springframework.transaction.annotation.Transactional(
            readOnly = true,
            isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
    public BackupManifest write(UUID userId, OutputStream outputStream) throws IOException {
        OffsetDateTime exportedAt = OffsetDateTime.now();

        // Step 1: Query core ledger entity snapshots
        List<AccountSnapshot> accounts =
                accountRepo.findByUserId(userId).stream().map(this::toAccountSnapshot).toList();

        List<CategorySnapshot> categories =
                categoryRepo.findByUserIdOrderBySortOrderAscNameAsc(userId).stream()
                        .map(this::toCategorySnapshot)
                        .toList();

        List<TransactionSnapshot> transactions =
                transactionRepo.findByUserId(userId).stream()
                        .filter(t -> t.getDeletedAt() == null)
                        .map(this::toTransactionSnapshot)
                        .toList();

        List<BudgetSnapshot> budgets =
                budgetRepo.findByUserId(userId).stream().map(this::toBudgetSnapshot).toList();

        // Step 2: Compute SHA-256 digest over entity payloads
        String checksumSha256 = computePayloadChecksum(accounts, categories, transactions, budgets);

        BackupManifest manifest =
                new BackupManifest(
                        SCHEMA_VERSION,
                        APP_VERSION,
                        exportedAt,
                        userId,
                        accounts.size(),
                        categories.size(),
                        transactions.size(),
                        budgets.size(),
                        checksumSha256);

        // Step 3: Stream ZIP entries
        try (ZipOutputStream zos = new ZipOutputStream(outputStream)) {
            writeZipJsonEntry(zos, "manifest.json", manifest);
            writeZipJsonEntry(zos, "accounts.json", accounts);
            writeZipJsonEntry(zos, "categories.json", categories);
            writeZipJsonEntry(zos, "transactions.json", transactions);
            writeZipJsonEntry(zos, "budgets.json", budgets);
            zos.finish();
            zos.flush();
        }

        return manifest;
    }

    /** Captures only the wallet and active transactions that deletion will remove or convert. */
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    public DeletionSnapshot deletionSnapshot(UUID userId, UUID accountId) {
        AccountSnapshot account =
                accountRepo
                        .findByIdAndUserId(accountId, userId)
                        .map(this::toAccountSnapshot)
                        .orElseThrow(() -> new IllegalArgumentException("Backup account not found"));
        List<TransactionSnapshot> transactions =
                transactionRepo.findByUserId(userId).stream()
                        .filter(t -> t.getDeletedAt() == null)
                        .filter(
                                t ->
                                        accountId.equals(t.getAccount().getId())
                                                || (t.getToAccount() != null && accountId.equals(t.getToAccount().getId())))
                        .map(this::toTransactionSnapshot)
                        .sorted(java.util.Comparator.comparing(TransactionSnapshot::id))
                        .toList();
        return new DeletionSnapshot(account, transactions);
    }

    /** The subset a pre-deletion backup must preserve, independent of unrelated wallets. */
    public record DeletionSnapshot(AccountSnapshot account, List<TransactionSnapshot> transactions) {}

    private void writeZipJsonEntry(ZipOutputStream zos, String entryName, Object data)
            throws IOException {
        ZipEntry entry = new ZipEntry(entryName);
        zos.putNextEntry(entry);
        byte[] jsonBytes = objectMapper.writeValueAsBytes(data);
        zos.write(jsonBytes);
        zos.closeEntry();
    }

    private String computePayloadChecksum(
            List<AccountSnapshot> accounts,
            List<CategorySnapshot> categories,
            List<TransactionSnapshot> transactions,
            List<BudgetSnapshot> budgets) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            md.update(objectMapper.writeValueAsBytes(accounts));
            md.update(objectMapper.writeValueAsBytes(categories));
            md.update(objectMapper.writeValueAsBytes(transactions));
            md.update(objectMapper.writeValueAsBytes(budgets));
            return HexFormat.of().formatHex(md.digest());
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 digest not available", ex);
        }
    }

    private AccountSnapshot toAccountSnapshot(AccountEntity entity) {
        return new AccountSnapshot(
                entity.getId(),
                entity.getName(),
                entity.getType(),
                entity.getCurrency(),
                entity.getIcon(),
                entity.getColor(),
                entity.getStartingBalance(),
                entity.getStartingBalanceAt(),
                entity.getCurrentBalance(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getProvider(),
                entity.getArchivedAt());
    }

    private CategorySnapshot toCategorySnapshot(CategoryEntity entity) {
        return new CategorySnapshot(
                entity.getId(),
                entity.getName(),
                entity.getType(),
                entity.getParent() != null ? entity.getParent().getId() : null,
                entity.getSortOrder(),
                entity.getIcon(),
                entity.getColor(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    private TransactionSnapshot toTransactionSnapshot(TransactionEntity entity) {
        return new TransactionSnapshot(
                entity.getId(),
                entity.getType(),
                entity.getAmount(),
                entity.getCurrency(),
                entity.getTxnDate(),
                entity.getAccount() != null ? entity.getAccount().getId() : null,
                entity.getToAccount() != null ? entity.getToAccount().getId() : null,
                entity.getCategory() != null ? entity.getCategory().getId() : null,
                entity.getCounterpartyName(),
                entity.getNote(),
                entity.getPostingStatus(),
                entity.getCreatedAt(),
                entity.getUpdatedAt(),
                entity.getIdempotencyKey(),
                transactionSources.find(entity.getId()).orElse(null),
                entity.getOriginKind(),
                entity.getOriginAccountId(),
                entity.getOriginAccountName(),
                entity.getOriginTransferDirection(),
                entity.getOriginOperationId(),
                entity.getOriginConvertedAt());
    }

    private BudgetSnapshot toBudgetSnapshot(BudgetEntity entity) {
        return new BudgetSnapshot(
                entity.getId(),
                entity.getCategory() != null ? entity.getCategory().getId() : null,
                entity.getCategory() != null ? entity.getCategory().getName() : null,
                entity.getAmount(),
                entity.getPeriod(),
                entity.getStartDate(),
                entity.getEndDate(),
                entity.getCreatedAt(),
                entity.getUpdatedAt());
    }

    /** Account entity snapshot format. */
    public record AccountSnapshot(
            UUID id,
            String name,
            String type,
            String currency,
            String icon,
            String color,
            BigDecimal startingBalance,
            LocalDate startingBalanceAt,
            BigDecimal currentBalance,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            AccountProvider provider,
            OffsetDateTime archivedAt) {

        /** Preserves compatibility with Schema 1.0 snapshots before archive metadata existed. */
        public AccountSnapshot(
                UUID id,
                String name,
                String type,
                String currency,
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

        /** Preserves compatibility with backup snapshots written before provider metadata existed. */
        public AccountSnapshot(
                UUID id,
                String name,
                String type,
                String currency,
                String icon,
                String color,
                BigDecimal startingBalance,
                LocalDate startingBalanceAt,
                BigDecimal currentBalance,
                OffsetDateTime createdAt,
                OffsetDateTime updatedAt) {
            this(
                    id,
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
    }

    /** Category entity snapshot format. */
    public record CategorySnapshot(
            UUID id,
            String name,
            String type,
            UUID parentId,
            Integer sortOrder,
            String icon,
            String color,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {}

    /** Transaction entity snapshot format. */
    public record TransactionSnapshot(
            UUID id,
            String type,
            BigDecimal amount,
            String currency,
            LocalDate txnDate,
            UUID accountId,
            UUID toAccountId,
            UUID categoryId,
            String counterpartyName,
            String note,
            String postingStatus,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt,
            String idempotencyKey,
            TransactionSource source,
            String originKind,
            UUID originAccountId,
            String originAccountName,
            String originTransferDirection,
            UUID originOperationId,
            OffsetDateTime originConvertedAt) {

        /** Preserves compatibility with Schema 1.0 snapshots before origin provenance was archived. */
        public TransactionSnapshot(
                UUID id,
                String type,
                BigDecimal amount,
                String currency,
                LocalDate txnDate,
                UUID accountId,
                UUID toAccountId,
                UUID categoryId,
                String counterpartyName,
                String note,
                String postingStatus,
                OffsetDateTime createdAt,
                OffsetDateTime updatedAt,
                String idempotencyKey,
                TransactionSource source) {
            this(
                    id,
                    type,
                    amount,
                    currency,
                    txnDate,
                    accountId,
                    toAccountId,
                    categoryId,
                    counterpartyName,
                    note,
                    postingStatus,
                    createdAt,
                    updatedAt,
                    idempotencyKey,
                    source,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }

        /** Preserves compatibility with snapshots written before import provenance was archived. */
        public TransactionSnapshot(
                UUID id,
                String type,
                BigDecimal amount,
                String currency,
                LocalDate txnDate,
                UUID accountId,
                UUID toAccountId,
                UUID categoryId,
                String counterpartyName,
                String note,
                String postingStatus,
                OffsetDateTime createdAt,
                OffsetDateTime updatedAt) {
            this(
                    id,
                    type,
                    amount,
                    currency,
                    txnDate,
                    accountId,
                    toAccountId,
                    categoryId,
                    counterpartyName,
                    note,
                    postingStatus,
                    createdAt,
                    updatedAt,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null,
                    null);
        }
    }

    /** Budget entity snapshot format. */
    public record BudgetSnapshot(
            UUID id,
            UUID categoryId,
            String categoryName,
            BigDecimal amount,
            String period,
            LocalDate startDate,
            LocalDate endDate,
            OffsetDateTime createdAt,
            OffsetDateTime updatedAt) {}
}
