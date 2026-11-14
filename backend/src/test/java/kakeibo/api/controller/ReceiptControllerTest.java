package kakeibo.api.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmReceiptRequest;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ConfirmReceiptResponse;
import kakeibo.api.contract.receipt.ReceiptOcrDtos.ReceiptDraftResponse;
import kakeibo.contexts.receipt.application.ReceiptDraftCommandService;
import kakeibo.contexts.receipt.application.ReceiptPostingCommandService;
import kakeibo.contexts.receipt.application.ReceiptQueryService;
import kakeibo.contexts.receipt.application.ReceiptQueryService.BoundingBoxResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptDraftResult;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ReceiptEvidenceResult;
import kakeibo.contexts.receipt.application.ReceiptUploadCommandService;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService;
import kakeibo.contexts.receipt.domain.ReceiptConfirmCommand;
import kakeibo.platform.security.UserPrincipal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.ObjectMapper;

class ReceiptControllerTest {

    private ReceiptUploadCommandService uploadCommandService;
    private ReceiptDraftCommandService draftCommandService;
    private ReceiptPostingCommandService postingCommandService;
    private ReceiptQueryService queryService;
    private ReceiptUploadIntentService uploadIntentService;
    private ObjectMapper objectMapper;
    private ReceiptController controller;

    private final UUID userId = UUID.randomUUID();
    private final UUID receiptId = UUID.randomUUID();
    private final UserPrincipal principal = new UserPrincipal(userId, "user@example.com", "USER");

    @BeforeEach
    void setUp() {
        uploadCommandService = mock(ReceiptUploadCommandService.class);
        draftCommandService = mock(ReceiptDraftCommandService.class);
        postingCommandService = mock(ReceiptPostingCommandService.class);
        queryService = mock(ReceiptQueryService.class);
        uploadIntentService = mock(ReceiptUploadIntentService.class);
        objectMapper = new ObjectMapper();
        controller =
                new ReceiptController(
                        uploadCommandService,
                        draftCommandService,
                        postingCommandService,
                        queryService,
                        uploadIntentService,
                        objectMapper);
    }

    @Test
    void confirmReceiptEnforcesExpectedVersionAndPassesToCommandService() {
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID txId = UUID.randomUUID();

        when(postingCommandService.confirmReceipt(
                        eq(receiptId), eq(userId), eq(3L), any(ReceiptConfirmCommand.class), any()))
                .thenReturn(txId);

        ConfirmReceiptRequest request =
                new ConfirmReceiptRequest(
                        "FamilyMart",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("750.00"),
                        accountId,
                        categoryId,
                        "Snacks",
                        List.of());

        ResponseEntity<ConfirmReceiptResponse> response =
                controller.confirmReceipt(principal, receiptId, 3L, "idem-1", null, request);

        assertThat(response.getBody()).isNotNull();
        assertThat(response.getBody().transactionId()).isEqualTo(txId);
        verify(postingCommandService)
                .confirmReceipt(
                        eq(receiptId), eq(userId), eq(3L), any(ReceiptConfirmCommand.class), eq("idem-1"));
    }

    @Test
    void confirmReceiptRejectsNullExpectedVersion() {
        ConfirmReceiptRequest request =
                new ConfirmReceiptRequest(
                        "FamilyMart",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("750.00"),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "Snacks",
                        List.of());

        assertThatThrownBy(
                        () -> controller.confirmReceipt(principal, receiptId, null, "idem-1", null, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("X-Expected-Version header is required");
    }

    @Test
    void confirmReceiptRejectsMissingIdempotencyKey() {
        ConfirmReceiptRequest request =
                new ConfirmReceiptRequest(
                        "FamilyMart",
                        LocalDate.now(),
                        "JPY",
                        new BigDecimal("750.00"),
                        UUID.randomUUID(),
                        UUID.randomUUID(),
                        "Snacks",
                        List.of());

        assertThatThrownBy(
                        () -> controller.confirmReceipt(principal, receiptId, 1L, null, null, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining(
                        "Idempotency key header (X-Idempotency-Key or Idempotency-Key) is required");
    }

    @Test
    void getDraftReturnsAllFieldsIncludingEvidenceAndTotalAmount() {
        UUID draftId = UUID.randomUUID();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID evidenceId = UUID.randomUUID();
        UUID pageId = UUID.randomUUID();

        ReceiptEvidenceResult evidence =
                new ReceiptEvidenceResult(
                        evidenceId,
                        "totalAmount",
                        pageId,
                        new BoundingBoxResult(100, 200, 300, 400),
                        "750",
                        new BigDecimal("0.95"));

        ReceiptDraftResult draftResult =
                new ReceiptDraftResult(
                        draftId,
                        receiptId,
                        "FamilyMart",
                        LocalDate.of(2026, 9, 10),
                        "JPY",
                        new BigDecimal("700.00"),
                        new BigDecimal("50.00"),
                        new BigDecimal("750.00"),
                        new BigDecimal("750.00"),
                        accountId,
                        categoryId,
                        "Drinks & snacks",
                        List.of(),
                        List.of(evidence),
                        List.of(),
                        new BigDecimal("0.98"),
                        null,
                        2L,
                        OffsetDateTime.now(),
                        true);

        when(queryService.getDraft(any())).thenReturn(draftResult);

        ResponseEntity<ReceiptDraftResponse> response = controller.getDraft(principal, receiptId);

        assertThat(response.getBody()).isNotNull();
        ReceiptDraftResponse body = response.getBody();
        assertThat(body.totalAmount()).isEqualByComparingTo(new BigDecimal("750.00"));
        assertThat(body.accountId()).isEqualTo(accountId);
        assertThat(body.note()).isEqualTo("Drinks & snacks");
        assertThat(body.evidence()).hasSize(1);
        assertThat(body.evidence().get(0).fieldPath()).isEqualTo("totalAmount");
        assertThat(body.evidence().get(0).boundingBox().ymin()).isEqualTo(100);
    }
}
