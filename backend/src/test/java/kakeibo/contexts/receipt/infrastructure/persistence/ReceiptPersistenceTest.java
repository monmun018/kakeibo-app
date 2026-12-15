package kakeibo.contexts.receipt.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptState;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(classes = ReceiptSchemaMigrationTest.TestConfig.class)
@Import({JpaReceiptRepository.class, JpaReceiptDraftRepository.class})
@Transactional
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ReceiptPersistenceTest {

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:18-alpine");

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @Autowired private ReceiptRepository receiptRepo;

    @Autowired private ReceiptDraftRepository draftRepo;

    @Autowired private JdbcTemplate jdbcTemplate;

    private UUID ownerId;

    @BeforeEach
    void setUp() {
        ownerId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO users (id, email, password_hash, role, base_currency) VALUES (?, ?, ?, ?, ?)",
                ownerId,
                "test-" + ownerId + "@example.com",
                "hash",
                "USER",
                "VND");
    }

    @Test
    @DisplayName("Persists and reloads Receipt root aggregate and ReceiptDraft entity")
    void persistsReceiptAndDraftWithIsolatedLifecycle() {
        UUID receiptId = UUID.randomUUID();
        Receipt receipt = new Receipt(receiptId, ownerId, ReceiptState.REVIEW_READY, 0L);
        receiptRepo.save(receipt);

        ReceiptDraft draft =
                new ReceiptDraft(
                        UUID.randomUUID(),
                        receiptId,
                        0L,
                        "Lawson",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("1280.00"));
        draftRepo.save(draft);

        Receipt reloaded = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(reloaded.getState()).isEqualTo(ReceiptState.REVIEW_READY);

        ReceiptDraft draftReloaded = draftRepo.findByReceiptId(receiptId).orElseThrow();
        assertThat(draftReloaded.getMerchantName()).isEqualTo("Lawson");
        assertThat(draftReloaded.getTotalAmount()).isEqualByComparingTo(new BigDecimal("1280.00"));
    }

    @Test
    @DisplayName("findPage retrieves chronological receipts for owner with filtering")
    void findPageRetrievesReceipts() {
        Receipt r1 = new Receipt(UUID.randomUUID(), ownerId, ReceiptState.REVIEW_READY, 0L);
        r1.setMerchantSummary("Store 1");
        receiptRepo.save(r1);

        Receipt r2 = new Receipt(UUID.randomUUID(), ownerId, ReceiptState.POSTED, 0L);
        r2.setMerchantSummary("Store 2");
        receiptRepo.save(r2);

        Receipt cancelled = new Receipt(UUID.randomUUID(), ownerId, ReceiptState.CANCELLED, 0L);
        receiptRepo.save(cancelled);

        List<Receipt> all = receiptRepo.findPage(ownerId, null, null, null, 10);
        assertThat(all).extracting(Receipt::getId).containsExactlyInAnyOrder(r1.getId(), r2.getId());
        assertThat(receiptRepo.findPage(ownerId, ReceiptState.CANCELLED, null, null, 10))
                .extracting(Receipt::getId)
                .containsExactly(cancelled.getId());

        List<Receipt> filtered =
                receiptRepo.findPage(ownerId, ReceiptState.REVIEW_READY, null, null, 10);
        assertThat(filtered).hasSize(1);
        assertThat(filtered.get(0).getMerchantSummary()).isEqualTo("Store 1");
    }
}
