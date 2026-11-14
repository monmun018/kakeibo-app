package kakeibo.contexts.dataportability.backup.infrastructure;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class JsonBackupWriterTest {

    private AccountJpaRepository accountRepo;
    private CategoryJpaRepository categoryRepo;
    private TransactionJpaRepository transactionRepo;
    private TransactionSourceRepository transactionSources;
    private BudgetJpaRepository budgetRepo;
    private ObjectMapper objectMapper;
    private JsonBackupWriter writer;

    @BeforeEach
    void setUp() {
        accountRepo = mock(AccountJpaRepository.class);
        categoryRepo = mock(CategoryJpaRepository.class);
        transactionRepo = mock(TransactionJpaRepository.class);
        transactionSources = mock(TransactionSourceRepository.class);
        budgetRepo = mock(BudgetJpaRepository.class);
        objectMapper = new ObjectMapper();
        writer =
                new JsonBackupWriter(
                        accountRepo,
                        categoryRepo,
                        transactionRepo,
                        budgetRepo,
                        transactionSources,
                        objectMapper);
    }

    @Test
    @DisplayName("Should write all 5 JSON entries and compute valid manifest")
    void shouldWriteCompleteBackupArchive() throws Exception {
        UUID userId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();

        AccountEntity account = new AccountEntity();
        account.setId(accountId);
        account.setUserId(userId);
        account.setName("Cash");
        account.setType("cash");
        account.setCurrency("JPY");
        account.setCurrentBalance(BigDecimal.valueOf(10000));
        account.setProvider(AccountProvider.MUFG);
        account.setArchivedAt(OffsetDateTime.parse("2026-08-01T09:00:00Z"));
        when(accountRepo.findByUserId(userId)).thenReturn(List.of(account));

        CategoryEntity category = new CategoryEntity();
        category.setId(categoryId);
        category.setUserId(userId);
        category.setName("Groceries");
        category.setType("expense");
        category.setSortOrder(1);
        when(categoryRepo.findByUserIdOrderBySortOrderAscNameAsc(userId)).thenReturn(List.of(category));

        TransactionEntity transaction = new TransactionEntity();
        transaction.setId(UUID.randomUUID());
        transaction.setUserId(userId);
        TransactionSource source = new TransactionSource((short) 101, accountId, "doc-1", (short) 1);
        when(transactionSources.find(transaction.getId())).thenReturn(Optional.of(source));
        transaction.setAccount(account);
        transaction.setCategory(category);
        transaction.setType("expense");
        transaction.setAmount(BigDecimal.valueOf(1500));
        transaction.setCurrency("JPY");
        transaction.setTxnDate(LocalDate.of(2026, 8, 1));
        transaction.setCreatedAt(OffsetDateTime.parse("2026-08-01T10:00:00Z"));
        transaction.setUpdatedAt(OffsetDateTime.parse("2026-08-01T12:00:00Z"));
        transaction.setOriginKind("account_deletion_transfer");
        transaction.setOriginAccountName("Old Bank");
        transaction.setOriginTransferDirection("INCOMING");
        when(transactionRepo.findByUserId(userId)).thenReturn(List.of(transaction));

        BudgetEntity budget = new BudgetEntity();
        budget.setId(UUID.randomUUID());
        budget.setUserId(userId);
        budget.setCategory(category);
        budget.setAmount(BigDecimal.valueOf(50000));
        budget.setPeriod("monthly");
        budget.setStartDate(LocalDate.of(2026, 8, 1));
        budget.setEndDate(LocalDate.of(2026, 8, 31));
        when(budgetRepo.findByUserId(userId)).thenReturn(List.of(budget));

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        BackupManifest manifest = writer.write(userId, outputStream);

        assertThat(manifest.schemaVersion()).isEqualTo("2.0");
        assertThat(manifest.accountCount()).isEqualTo(1);
        assertThat(manifest.categoryCount()).isEqualTo(1);
        assertThat(manifest.transactionCount()).isEqualTo(1);
        assertThat(manifest.budgetCount()).isEqualTo(1);
        assertThat(manifest.totalEntities()).isEqualTo(4);
        assertThat(manifest.checksumSha256()).isNotEmpty();

        // Verify ZIP contains 5 expected files
        Map<String, byte[]> entries = new HashMap<>();
        try (ZipInputStream zis =
                new ZipInputStream(new ByteArrayInputStream(outputStream.toByteArray()))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                entries.put(entry.getName(), zis.readAllBytes());
                zis.closeEntry();
            }
        }

        assertThat(entries).containsKey("manifest.json");
        assertThat(entries).containsKey("accounts.json");
        assertThat(entries).containsKey("categories.json");
        assertThat(entries).containsKey("transactions.json");
        assertThat(entries).containsKey("budgets.json");

        String txnsJson =
                new String(entries.get("transactions.json"), StandardCharsets.UTF_8);
        assertThat(txnsJson).contains("2026-08-01T12:00:00Z");
        assertThat(txnsJson).contains("\"originKind\":\"account_deletion_transfer\"");
        assertThat(txnsJson).contains("\"originAccountName\":\"Old Bank\"");
        assertThat(txnsJson).contains("\"originTransferDirection\":\"INCOMING\"");

        String accountsJson =
                new String(entries.get("accounts.json"), StandardCharsets.UTF_8);
        assertThat(accountsJson).contains("\"provider\":\"MUFG\"");
        assertThat(accountsJson).contains("\"archivedAt\":\"2026-08-01T09:00:00Z\"");
        String transactionsJson =
                new String(entries.get("transactions.json"), StandardCharsets.UTF_8);
        assertThat(transactionsJson).contains("\"sourceDocumentRef\":\"doc-1\"");
    }
}
