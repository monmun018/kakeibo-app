package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptDraftRepository;
import kakeibo.contexts.receipt.application.ReceiptRepository;
import kakeibo.contexts.receipt.domain.model.Receipt;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptDraftRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(classes = ReceiptSchemaMigrationTest.TestConfig.class)
@Import({JpaReceiptRepository.class, JpaReceiptDraftRepository.class})
@Transactional
class ReceiptPersistenceTest {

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
}
