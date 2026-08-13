package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_DRAFT_NOT_READY;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_PREVIEW_ACCESS_DENIED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptCursorCodec.Cursor;
import kakeibo.contexts.receipt.application.port.ReceiptConfigurationPort;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenPort;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenPort.PreviewClaims;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Owns read-only Receipt history, detail, draft, and preview application flows. */
@Service
@RequiredArgsConstructor
public class ReceiptQueryService {

  private static final int DEFAULT_LIMIT = 20;
  private static final int MAX_LIMIT = 100;

  private final ReceiptSessionRepository receiptSessions;
  private final ReceiptJobRepository receiptJobs;
  private final ReceiptDraftRepository receiptDrafts;
  private final ReceiptObjectStoragePort objectStorage;
  private final ReceiptConfigurationPort configuration;
  private final ReceiptPreviewTokenPort previewTokens;
  private final ReceiptCursorCodec cursorCodec;
  private final ReceiptResultMapper resultMapper;

  /** Returns an ownership-filtered cursor page without waiting for asynchronous projections. */
  @Transactional(readOnly = true)
  public ListReceiptsResult listReceipts(ListReceiptsQuery query) {
    int limit =
        query.limit() == null ? DEFAULT_LIMIT : Math.min(Math.max(query.limit(), 1), MAX_LIMIT);
    Cursor cursor = cursorCodec.decode(query.cursor());
    List<ReceiptSession> rows =
        receiptSessions.findPage(
            query.userId(),
            query.status(),
            cursor != null ? cursor.createdAt() : null,
            cursor != null ? cursor.id() : null,
            limit + 1);
    String nextCursor = null;
    if (rows.size() > limit) {
      ReceiptSession tail = rows.get(limit - 1);
      nextCursor = cursorCodec.encode(tail.getCreatedAt(), tail.getId());
      rows = rows.subList(0, limit);
    }
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    List<ReceiptListItemResult> items =
        rows.stream()
            .map(session -> resultMapper.toListItem(session, buildPreview(session, now)))
            .toList();
    return new ListReceiptsResult(items, nextCursor);
  }

  /** Loads an ownership-filtered receipt view from authoritative Receipt state. */
  @Transactional(readOnly = true)
  public ReceiptDetailResult getReceipt(GetReceiptQuery query) {
    ReceiptSession session =
        receiptSessions
            .findOwned(query.receiptId(), query.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    ReceiptProcessingJob latestJob =
        receiptJobs.findAll(session.getId()).stream().findFirst().orElse(null);
    ReceiptDraft draft = receiptDrafts.findByReceiptId(session.getId()).orElse(null);
    return resultMapper.toReceiptDetail(
        session, draft, latestJob, buildPreview(session, OffsetDateTime.now(ZoneOffset.UTC)));
  }

  /** Loads the current editable draft and optimistic version for an owned receipt. */
  @Transactional(readOnly = true)
  public ReceiptDraftResult getDraft(GetDraftQuery query) {
    ReceiptSession session =
        receiptSessions
            .findOwned(query.receiptId(), query.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())
        && !STATUS_CONFIRMED.equals(session.getReceiptStatus())) {
      throw new ConflictException(ERROR_DRAFT_NOT_READY);
    }
    ReceiptDraft draft =
        receiptDrafts
            .findByReceiptId(session.getId())
            .orElseThrow(() -> new NotFoundException("Draft not found"));
    return resultMapper.toDraftResult(draft);
  }

  /** Issues short-lived preview access for an owned stored receipt. */
  @Transactional(readOnly = true)
  public PreviewResult getPreview(GetPreviewQuery query) {
    ReceiptSession session =
        receiptSessions
            .findOwned(query.receiptId(), query.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    PreviewResult preview = buildPreview(session, OffsetDateTime.now(ZoneOffset.UTC));
    if (preview == null) {
      throw new ConflictException(ERROR_PREVIEW_ACCESS_DENIED);
    }
    return preview;
  }

  /** Returns private receipt bytes after validating the scoped preview token. */
  @Transactional(readOnly = true)
  public PreviewContentResult loadPreviewContent(UUID receiptId, String previewToken) {
    PreviewClaims claims = previewTokens.parse(previewToken);
    if (!receiptId.equals(claims.receiptId())) {
      throw new IllegalArgumentException(ERROR_PREVIEW_ACCESS_DENIED);
    }
    ReceiptSession session =
        receiptSessions
            .findOwned(receiptId, claims.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    if (session.getObjectKey() == null || !objectStorage.exists(session.getObjectKey())) {
      throw new NotFoundException("Preview not found");
    }
    return new PreviewContentResult(
        objectStorage.read(session.getObjectKey()),
        session.getOriginalContentType(),
        session.getOriginalFileName());
  }

  private PreviewResult buildPreview(ReceiptSession session, OffsetDateTime now) {
    if (session.getObjectKey() == null
        || !isPreviewable(session.getOriginalContentType())
        || !objectStorage.exists(session.getObjectKey())) {
      return null;
    }
    Duration ttl = Duration.ofMinutes(configuration.previewUrlTtlMinutes());
    OffsetDateTime expiresAt = now.plus(ttl);
    String token = previewTokens.generate(session.getUserId(), session.getId(), ttl);
    String url = "/receipts/" + session.getId() + "/preview/content?token=" + token;
    return new PreviewResult(url, expiresAt, session.getOriginalContentType());
  }

  private boolean isPreviewable(String contentType) {
    String normalized = contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
    return "image/jpeg".equals(normalized)
        || "image/png".equals(normalized)
        || "application/pdf".equals(normalized);
  }

  /** Defines ownership, optional state filtering and cursor pagination for receipt history. */
  public record ListReceiptsQuery(UUID userId, String status, String cursor, Integer limit) {}

  /** Contains one receipt page and an opaque cursor when more history is available. */
  public record ListReceiptsResult(List<ReceiptListItemResult> items, String nextCursor) {}

  /** Compact receipt history projection. */
  public record ReceiptListItemResult(
      UUID receiptId,
      OffsetDateTime uploadedAt,
      String receiptStatus,
      String merchantPreview,
      BigDecimal totalPreview,
      String currencyPreview,
      String previewUrl,
      OffsetDateTime previewUrlExpiresAt,
      boolean retryable) {}

  /** Identifies a receipt detail query constrained by its owner. */
  public record GetReceiptQuery(UUID userId, UUID receiptId) {}

  /** Authoritative receipt detail assembled from session, draft and latest job state. */
  public record ReceiptDetailResult(
      UUID receiptId,
      String receiptStatus,
      String processingStage,
      OffsetDateTime uploadedAt,
      FileInfoResult file,
      PreviewResult preview,
      List<WarningResult> warnings,
      ErrorResult error,
      DraftSummaryResult draftSummary,
      ProcessingAuditResult audit,
      UUID confirmedTransactionId,
      boolean retryable,
      JobInfoResult latestJob) {}

  /** Immutable metadata describing the originally uploaded file. */
  public record FileInfoResult(String fileName, String contentType, long sizeBytes) {}

  /** Short-lived application link and media type for previewable receipt content. */
  public record PreviewResult(String url, OffsetDateTime expiresAt, String contentType) {}

  /** Client-visible warning that does not fail Receipt processing. */
  public record WarningResult(String code, String message) {}

  /** Client-visible failure information for a receipt or processing attempt. */
  public record ErrorResult(String code, String message) {}

  /** Compact draft information embedded in a receipt detail response. */
  public record DraftSummaryResult(
      UUID draftId,
      String merchantName,
      BigDecimal total,
      String currency,
      OffsetDateTime updatedAt) {}

  /** Latest processing-attempt state shown with a receipt. */
  public record JobInfoResult(
      UUID jobId,
      String jobStatus,
      String stage,
      int attemptNo,
      String errorCode,
      String errorMessage,
      ProcessingAuditResult audit,
      OffsetDateTime startedAt,
      OffsetDateTime finishedAt) {}

  /** Identifies the OCR and parser implementations that produced persisted Receipt data. */
  public record ProcessingAuditResult(
      String ocrProvider,
      String ocrEngine,
      String parserProvider,
      String parserModel,
      String parserPromptVersion) {}

  /** Identifies the current draft query through its owning receipt. */
  public record GetDraftQuery(UUID userId, UUID receiptId) {}

  /** Editable receipt fields plus the optimistic version required for the next mutation. */
  public record ReceiptDraftResult(
      UUID draftId,
      UUID receiptId,
      String merchantName,
      LocalDate purchasedAt,
      String currency,
      BigDecimal subtotal,
      BigDecimal tax,
      BigDecimal total,
      UUID categoryId,
      List<DraftItemResult> items,
      List<WarningResult> warnings,
      BigDecimal confidenceScore,
      ProcessingAuditResult audit,
      long version,
      OffsetDateTime updatedAt,
      boolean editable) {}

  /** Normalized line item returned at the Receipt query boundary. */
  public record DraftItemResult(
      String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}

  /** Identifies an owned receipt for which preview access should be issued. */
  public record GetPreviewQuery(UUID userId, UUID receiptId) {}

  /** Private preview payload returned after scoped token validation. */
  public record PreviewContentResult(byte[] bytes, String contentType, String fileName) {}
}
