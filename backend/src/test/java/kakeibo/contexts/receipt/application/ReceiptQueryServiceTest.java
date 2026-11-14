package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptQueryService.GetDraftQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.GetPreviewQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.GetReceiptQuery;
import kakeibo.contexts.receipt.application.ReceiptQueryService.ListReceiptsQuery;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenCodec;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenCodec.PreviewClaims;
import kakeibo.contexts.receipt.application.port.ReceiptProcessingPolicy;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptAsset;
import kakeibo.contexts.receipt.domain.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraft;
import kakeibo.contexts.receipt.domain.ReceiptDraftItemRepository;
import kakeibo.contexts.receipt.domain.ReceiptDraftRepository;
import kakeibo.contexts.receipt.domain.ReceiptEvidenceRepository;
import kakeibo.contexts.receipt.domain.ReceiptPostingRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.ReceiptRunState;
import kakeibo.contexts.receipt.domain.ReceiptState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

@ExtendWith(MockitoExtension.class)
class ReceiptQueryServiceTest {

    private static final UUID USER_ID = UUID.fromString("00000000-0000-7000-8000-000000000021");
    private static final UUID RECEIPT_ID = UUID.fromString("00000000-0000-7000-8000-000000000022");

    @Mock private ReceiptRepository receiptRepository;
    @Mock private ReceiptAssetRepository receiptAssetRepository;
    @Mock private ReceiptDraftRepository receiptDraftRepository;
    @Mock private ReceiptDraftItemRepository receiptDraftItemRepository;
    @Mock private ReceiptEvidenceRepository receiptEvidenceRepository;
    @Mock private ReceiptRunRepository receiptRunRepository;
    @Mock private ReceiptPostingRepository receiptPostingRepository;
    @Mock private ReceiptObjectStoragePort objectStorage;
    @Mock private ReceiptProcessingPolicy configuration;
    @Mock private ReceiptPreviewTokenCodec previewTokens;
    @Spy private ReceiptCursorCodec cursorCodec = new ReceiptCursorCodec();
    @Spy private ReceiptJsonCodec jsonCodec = new ReceiptJsonCodec(new ObjectMapper());
    @Spy private ReceiptResultMapper resultMapper = new ReceiptResultMapper(jsonCodec);

    @InjectMocks private ReceiptQueryService queries;

    @Test
    void listsOnePageAndReturnsCursorFromLastIncludedReceipt() {
        Receipt first = receipt(RECEIPT_ID, "First Store", "1200", "2026-08-12T02:00:00Z");
        Receipt extra =
                receipt(
                        UUID.fromString("00000000-0000-7000-8000-000000000023"),
                        "Second Store",
                        "800",
                        "2026-08-12T01:00:00Z");
        when(receiptRepository.findPage(USER_ID, null, null, null, 2))
                .thenReturn(List.of(first, extra));

        var result = queries.listReceipts(new ListReceiptsQuery(USER_ID, null, null, 1));

        assertThat(result.items())
                .singleElement()
                .satisfies(
                        item -> {
                            assertThat(item.receiptId()).isEqualTo(RECEIPT_ID);
                            assertThat(item.merchantPreview()).isEqualTo("First Store");
                            assertThat(item.totalPreview()).isEqualByComparingTo("1200");
                        });
        assertThat(cursorCodec.decode(result.nextCursor()))
                .isEqualTo(new ReceiptCursorCodec.Cursor(first.getCreatedAt(), RECEIPT_ID));
    }

    @Test
    void returnsReceiptDetailFromOwnedAuthoritativeState() {
        Receipt receipt = receipt(RECEIPT_ID, "Store", "1200", "2026-08-12T02:00:00Z");
        ReceiptDraft draft = draft(receipt.getId());
        ReceiptRun run = new ReceiptRun();
        run.setId(UUID.fromString("00000000-0000-7000-8000-000000000024"));
        run.setReceiptId(RECEIPT_ID);
        run.setState(ReceiptRunState.SUCCEEDED);
        run.setStage(ReceiptRunStage.COMPLETED);
        run.setAttempt(1);
        when(receiptRepository.findByIdAndOwnerId(RECEIPT_ID, USER_ID))
                .thenReturn(Optional.of(receipt));
        when(receiptRunRepository.findByReceiptIdOrderByAttemptDesc(RECEIPT_ID))
                .thenReturn(List.of(run));
        when(receiptDraftRepository.findByReceiptId(RECEIPT_ID)).thenReturn(Optional.of(draft));

        var result = queries.getReceipt(new GetReceiptQuery(USER_ID, RECEIPT_ID));

        assertThat(result.receiptId()).isEqualTo(RECEIPT_ID);
        assertThat(result.draftSummary().merchantName()).isEqualTo("Store");
        assertThat(result.latestJob().jobStatus()).isEqualTo(ReceiptRunState.SUCCEEDED.name());
    }

    @Test
    void returnsEditableDraftForOwnedReviewableReceipt() {
        Receipt receipt = receipt(RECEIPT_ID, "Store", "1200", "2026-08-12T02:00:00Z");
        ReceiptDraft draft = draft(receipt.getId());
        when(receiptRepository.findByIdAndOwnerId(RECEIPT_ID, USER_ID))
                .thenReturn(Optional.of(receipt));
        when(receiptDraftRepository.findByReceiptId(RECEIPT_ID)).thenReturn(Optional.of(draft));

        var result = queries.getDraft(new GetDraftQuery(USER_ID, RECEIPT_ID));

        assertThat(result.draftId()).isEqualTo(draft.getId());
        assertThat(result.merchantName()).isEqualTo("Store");
        assertThat(result.editable()).isTrue();
    }

    @Test
    void issuesScopedPreviewForOwnedStoredReceipt() {
        Receipt receipt = receipt(RECEIPT_ID, "Store", "1200", "2026-08-12T02:00:00Z");
        ReceiptAsset asset =
                asset(RECEIPT_ID, "receipts/original.pdf", "application/pdf", "receipt.pdf");
        when(receiptRepository.findByIdAndOwnerId(RECEIPT_ID, USER_ID))
                .thenReturn(Optional.of(receipt));
        when(receiptAssetRepository.findByReceiptIdOrderByOrdinalAsc(RECEIPT_ID))
                .thenReturn(List.of(asset));
        when(objectStorage.exists("receipts/original.pdf")).thenReturn(true);
        when(configuration.previewUrlTtlMinutes()).thenReturn(10);
        when(previewTokens.generate(eq(USER_ID), eq(RECEIPT_ID), any())).thenReturn("preview-token");

        var result = queries.getPreview(new GetPreviewQuery(USER_ID, RECEIPT_ID));

        assertThat(result.url())
                .isEqualTo("/receipts/" + RECEIPT_ID + "/preview/content?token=preview-token");
        assertThat(result.contentType()).isEqualTo("application/pdf");
    }

    @Test
    void loadsPreviewBytesOnlyForReceiptScopedToken() {
        Receipt receipt = receipt(RECEIPT_ID, "Store", "1200", "2026-08-12T02:00:00Z");
        ReceiptAsset asset =
                asset(RECEIPT_ID, "receipts/original.pdf", "application/pdf", "receipt.pdf");
        when(previewTokens.parse("preview-token")).thenReturn(new PreviewClaims(USER_ID, RECEIPT_ID));
        when(receiptRepository.findByIdAndOwnerId(RECEIPT_ID, USER_ID))
                .thenReturn(Optional.of(receipt));
        when(receiptAssetRepository.findByReceiptIdOrderByOrdinalAsc(RECEIPT_ID))
                .thenReturn(List.of(asset));
        when(objectStorage.exists("receipts/original.pdf")).thenReturn(true);
        when(objectStorage.read("receipts/original.pdf")).thenReturn(new byte[] {1, 2, 3});

        var result = queries.loadPreviewContent(RECEIPT_ID, "preview-token");

        assertThat(result.bytes()).containsExactly(1, 2, 3);
        assertThat(result.fileName()).isEqualTo("receipt.pdf");
    }

    private Receipt receipt(UUID id, String merchant, String total, String createdAt) {
        Receipt receipt = new Receipt();
        receipt.setId(id);
        receipt.setOwnerId(USER_ID);
        receipt.setState(ReceiptState.REVIEW_READY);
        receipt.setCreatedAt(OffsetDateTime.parse(createdAt));
        receipt.setUpdatedAt(OffsetDateTime.parse(createdAt));
        receipt.setMerchantSummary(merchant);
        receipt.setTotalSummary(new BigDecimal(total));
        receipt.setCurrencySummary("JPY");
        return receipt;
    }

    private ReceiptAsset asset(UUID receiptId, String objectKey, String mimeType, String fileName) {
        ReceiptAsset asset = new ReceiptAsset();
        asset.setId(UUID.randomUUID());
        asset.setReceiptId(receiptId);
        asset.setOrdinal(1);
        asset.setObjectKey(objectKey);
        asset.setMimeType(mimeType);
        asset.setFileName(fileName);
        asset.setSizeBytes(4L);
        return asset;
    }

    private ReceiptDraft draft(UUID receiptId) {
        ReceiptDraft draft = new ReceiptDraft();
        draft.setId(UUID.fromString("00000000-0000-7000-8000-000000000025"));
        draft.setReceiptId(receiptId);
        draft.setMerchantName("Store");
        draft.setTransactionDate(LocalDate.of(2026, 8, 12));
        draft.setCurrency("JPY");
        draft.setTotalAmount(new BigDecimal("1200"));
        draft.setValidationWarnings("[]");
        draft.setUpdatedAt(OffsetDateTime.parse("2026-08-12T02:05:00Z"));
        draft.setVersion(1L);
        return draft;
    }
}
