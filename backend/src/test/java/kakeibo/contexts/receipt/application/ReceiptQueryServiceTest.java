package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_SUCCEEDED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_DRAFT_READY;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;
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
import kakeibo.contexts.receipt.application.port.ReceiptConfigurationPort;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenPort;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenPort.PreviewClaims;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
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

  @Mock private ReceiptSessionRepository receiptSessions;
  @Mock private ReceiptJobRepository receiptJobs;
  @Mock private ReceiptDraftRepository receiptDrafts;
  @Mock private ReceiptObjectStoragePort objectStorage;
  @Mock private ReceiptConfigurationPort configuration;
  @Mock private ReceiptPreviewTokenPort previewTokens;
  @Spy private ReceiptCursorCodec cursorCodec = new ReceiptCursorCodec();
  @Spy private ReceiptJsonCodec jsonCodec = new ReceiptJsonCodec(new ObjectMapper());
  @Spy private ReceiptResultMapper resultMapper = new ReceiptResultMapper(jsonCodec);

  @InjectMocks private ReceiptQueryService queries;

  @Test
  void listsOnePageAndReturnsCursorFromLastIncludedReceipt() {
    ReceiptSession first = session(RECEIPT_ID, "First Store", "1200", "2026-08-12T02:00:00Z");
    ReceiptSession extra =
        session(
            UUID.fromString("00000000-0000-7000-8000-000000000023"),
            "Second Store",
            "800",
            "2026-08-12T01:00:00Z");
    when(receiptSessions.findPage(USER_ID, null, null, null, 2)).thenReturn(List.of(first, extra));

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
    ReceiptSession session = session(RECEIPT_ID, "Store", "1200", "2026-08-12T02:00:00Z");
    ReceiptDraft draft = draft(session);
    ReceiptProcessingJob job = new ReceiptProcessingJob();
    job.setId(UUID.fromString("00000000-0000-7000-8000-000000000024"));
    job.setReceipt(session);
    job.setJobStatus(JOB_SUCCEEDED);
    job.setStage(STAGE_DRAFT_READY);
    job.setAttemptNo(1);
    when(receiptSessions.findOwned(RECEIPT_ID, USER_ID)).thenReturn(Optional.of(session));
    when(receiptJobs.findAll(RECEIPT_ID)).thenReturn(List.of(job));
    when(receiptDrafts.findByReceiptId(RECEIPT_ID)).thenReturn(Optional.of(draft));

    var result = queries.getReceipt(new GetReceiptQuery(USER_ID, RECEIPT_ID));

    assertThat(result.receiptId()).isEqualTo(RECEIPT_ID);
    assertThat(result.draftSummary().merchantName()).isEqualTo("Store");
    assertThat(result.latestJob().jobStatus()).isEqualTo(JOB_SUCCEEDED);
  }

  @Test
  void returnsEditableDraftForOwnedReviewableReceipt() {
    ReceiptSession session = session(RECEIPT_ID, "Store", "1200", "2026-08-12T02:00:00Z");
    ReceiptDraft draft = draft(session);
    when(receiptSessions.findOwned(RECEIPT_ID, USER_ID)).thenReturn(Optional.of(session));
    when(receiptDrafts.findByReceiptId(RECEIPT_ID)).thenReturn(Optional.of(draft));

    var result = queries.getDraft(new GetDraftQuery(USER_ID, RECEIPT_ID));

    assertThat(result.draftId()).isEqualTo(draft.getId());
    assertThat(result.merchantName()).isEqualTo("Store");
    assertThat(result.editable()).isTrue();
  }

  @Test
  void issuesScopedPreviewForOwnedStoredReceipt() {
    ReceiptSession session = session(RECEIPT_ID, "Store", "1200", "2026-08-12T02:00:00Z");
    session.setObjectKey("receipts/original.pdf");
    session.setOriginalContentType("application/pdf");
    when(receiptSessions.findOwned(RECEIPT_ID, USER_ID)).thenReturn(Optional.of(session));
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
    ReceiptSession session = session(RECEIPT_ID, "Store", "1200", "2026-08-12T02:00:00Z");
    session.setObjectKey("receipts/original.pdf");
    session.setOriginalContentType("application/pdf");
    session.setOriginalFileName("receipt.pdf");
    when(previewTokens.parse("preview-token")).thenReturn(new PreviewClaims(USER_ID, RECEIPT_ID));
    when(receiptSessions.findOwned(RECEIPT_ID, USER_ID)).thenReturn(Optional.of(session));
    when(objectStorage.exists("receipts/original.pdf")).thenReturn(true);
    when(objectStorage.read("receipts/original.pdf")).thenReturn(new byte[] {1, 2, 3});

    var result = queries.loadPreviewContent(RECEIPT_ID, "preview-token");

    assertThat(result.bytes()).containsExactly(1, 2, 3);
    assertThat(result.fileName()).isEqualTo("receipt.pdf");
  }

  private ReceiptSession session(UUID id, String merchant, String total, String createdAt) {
    ReceiptSession session = new ReceiptSession();
    session.setId(id);
    session.setUserId(USER_ID);
    session.setReceiptStatus(STATUS_READY_FOR_REVIEW);
    session.setCreatedAt(OffsetDateTime.parse(createdAt));
    session.setUploadedAt(OffsetDateTime.parse(createdAt));
    session.setOriginalFileName("receipt.pdf");
    session.setOriginalContentType("application/pdf");
    session.setOriginalSizeBytes(4);
    session.setMerchantPreview(merchant);
    session.setTotalPreview(new BigDecimal(total));
    session.setCurrencyPreview("JPY");
    return session;
  }

  private ReceiptDraft draft(ReceiptSession session) {
    ReceiptDraft draft = new ReceiptDraft();
    draft.setId(UUID.fromString("00000000-0000-7000-8000-000000000025"));
    draft.setReceipt(session);
    draft.setMerchantName("Store");
    draft.setPurchasedAt(LocalDate.of(2026, 8, 12));
    draft.setCurrency("JPY");
    draft.setTotal(new BigDecimal("1200"));
    draft.setItemsJson("[]");
    draft.setWarningsJson("[]");
    draft.setUpdatedAt(OffsetDateTime.parse("2026-08-12T02:05:00Z"));
    draft.setVersion(1L);
    return draft;
  }
}
