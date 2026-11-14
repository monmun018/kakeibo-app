package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.bootstrap.KakeiboApplication;
import kakeibo.contexts.receipt.application.ReceiptDraftCommandService.UpdateDraftPatchCommand;
import kakeibo.contexts.receipt.domain.ReceiptConfirmCommand;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptJpaRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(
        classes = KakeiboApplication.class,
        properties = {
            "app.bank-imports.mongo.reconciliation-delay-ms=36000000",
            "receipt.outbox.enabled=false"
        })
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReceiptEndToEndIntegrationTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired private ReceiptDraftCommandService draftCommandService;

    @Autowired private ReceiptPostingCommandService postingCommandService;

    @Autowired private ReceiptJpaRepository receiptRepo;

    @Autowired private ReceiptDraftJpaRepository draftRepo;

    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName(
            "Complete lifecycle: patch draft autosave, atomic confirmation to ledger, and replay")
    void completeLifecycleFromDraftUpdateToLedgerPosting() {
        // Step 1: Seed test user, account, category, and review-ready receipt/draft
        UUID ownerUuid = UUID.randomUUID();
        String ownerId = ownerUuid.toString();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();

        jdbcTemplate.update(
                "INSERT INTO users (id, email, password_hash, created_at, updated_at) VALUES (?, ?, 'hash', now(), now()) ON CONFLICT DO NOTHING",
                ownerUuid,
                ownerId + "@example.com");

        jdbcTemplate.update(
                """
                INSERT INTO accounts (id, user_id, name, type, currency, starting_balance, current_balance, created_at, updated_at)
                VALUES (?, ?, 'Wallet', 'CASH', 'JPY', 10000.00, 10000.00, now(), now())
                """,
                accountId,
                ownerUuid);

        jdbcTemplate.update(
                "INSERT INTO categories (id, user_id, name, type, created_at, updated_at) VALUES (?, ?, 'Food', 'EXPENSE', now(), now())",
                categoryId,
                ownerUuid);

        jdbcTemplate.update(
                "INSERT INTO receipts (id, owner_id, state, version, expected_asset_count, created_at, updated_at) VALUES (?, ?, 'REVIEW_READY', 1, 1, now(), now())",
                receiptId,
                ownerUuid);

        jdbcTemplate.update(
                """
                INSERT INTO receipt_drafts (id, receipt_id, version, merchant_name, transaction_date, total_amount, currency, account_id, category_id, updated_at)
                VALUES (?, ?, 1, 'Initial Store', CURRENT_DATE, 500.00, 'JPY', ?, ?, now())
                """,
                UUID.randomUUID(),
                receiptId,
                accountId,
                categoryId);

        // Step 2: Autosave draft update with patch
        UpdateDraftPatchCommand patch =
                new UpdateDraftPatchCommand(
                        "FamilyMart",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("750.00"),
                        accountId,
                        categoryId,
                        "Snacks & drinks",
                        List.of());

        ReceiptDraft updated =
                draftCommandService.patchDraft(receiptId, ownerUuid, 1L, patch, "idem-patch-1");
        assertThat(updated.getVersion()).isEqualTo(2L);
        assertThat(updated.getMerchantName()).isEqualTo("FamilyMart");
        assertThat(updated.getTotalAmount()).isEqualByComparingTo(new BigDecimal("750.00"));

        // Step 3: Confirm draft into canonical ledger transaction
        ReceiptConfirmCommand confirmCommand =
                new ReceiptConfirmCommand(
                        "FamilyMart",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("750.00"),
                        accountId,
                        categoryId,
                        "Snacks & drinks");

        UUID txId =
                postingCommandService.confirmReceipt(
                        receiptId, ownerId, confirmCommand, "idem-confirm-1");
        assertThat(txId).isNotNull();

        // Step 4: Verify receipt state transitioned to POSTED
        String receiptState =
                jdbcTemplate.queryForObject(
                        "SELECT state FROM receipts WHERE id = ?", String.class, receiptId);
        assertThat(receiptState).isEqualTo(ReceiptState.POSTED.name());

        // Step 5: Verify posting was recorded
        int postingCount =
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM receipt_postings WHERE receipt_id = ? AND transaction_id = ?",
                        Integer.class,
                        receiptId,
                        txId);
        assertThat(postingCount).isEqualTo(1);

        // Step 6: Verify ledger transaction exists
        int txCount =
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM transactions WHERE id = ?", Integer.class, txId);
        assertThat(txCount).isEqualTo(1);

        // Step 7: Verify lost response replay returns identical transactionId without duplicating
        // posting
        UUID replayTxId =
                postingCommandService.confirmReceipt(
                        receiptId, ownerId, confirmCommand, "idem-confirm-1");
        assertThat(replayTxId).isEqualTo(txId);

        int recheckPostingCount =
                jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM receipt_postings WHERE receipt_id = ?", Integer.class, receiptId);
        assertThat(recheckPostingCount).isEqualTo(1);
    }
}
