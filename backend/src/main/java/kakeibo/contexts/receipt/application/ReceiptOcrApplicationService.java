package kakeibo.contexts.receipt.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.application.workflow.CleanupRawPayloadsUseCase;
import kakeibo.contexts.receipt.application.workflow.ConfirmDraftUseCase;
import kakeibo.contexts.receipt.application.workflow.FailTimedOutJobsUseCase;
import kakeibo.contexts.receipt.application.workflow.GetDraftUseCase;
import kakeibo.contexts.receipt.application.workflow.GetPreviewUseCase;
import kakeibo.contexts.receipt.application.workflow.GetReceiptUseCase;
import kakeibo.contexts.receipt.application.workflow.ListReceiptsUseCase;
import kakeibo.contexts.receipt.application.workflow.ProcessQueuedJobUseCase;
import kakeibo.contexts.receipt.application.workflow.RegisterUploadUseCase;
import kakeibo.contexts.receipt.application.workflow.RetryReceiptUseCase;
import kakeibo.contexts.receipt.application.workflow.UpdateDraftUseCase;
import kakeibo.contexts.receipt.application.workflow.UploadBinaryUseCase;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Exposes the stable synchronous application boundary for receipt commands and queries while
 * delegating each workflow to a focused use case.
 */
@Service
@RequiredArgsConstructor
public class ReceiptOcrApplicationService {

  private final RegisterUploadUseCase registerUploadUseCase;
  private final UploadBinaryUseCase uploadBinaryUseCase;
  private final RetryReceiptUseCase retryReceiptUseCase;
  private final ListReceiptsUseCase listReceiptsUseCase;
  private final GetReceiptUseCase getReceiptUseCase;
  private final GetDraftUseCase getDraftUseCase;
  private final GetPreviewUseCase getPreviewUseCase;
  private final UpdateDraftUseCase updateDraftUseCase;
  private final ConfirmDraftUseCase confirmDraftUseCase;
  private final ProcessQueuedJobUseCase processQueuedJobUseCase;
  private final CleanupRawPayloadsUseCase cleanupRawPayloadsUseCase;
  private final FailTimedOutJobsUseCase failTimedOutJobsUseCase;

  /** Registers upload intent and returns a short-lived instruction without accepting file bytes. */
  public RegisterUploadResult registerUpload(RegisterUploadCommand command) {
    return registerUploadUseCase.handle(command);
  }

  /**
   * Accepts the registered binary and atomically schedules its first durable processing attempt.
   */
  public UploadBinaryResult uploadBinary(UploadBinaryCommand command) {
    return uploadBinaryUseCase.handle(command);
  }

  /** Schedules a new attempt only when the receipt and its prior jobs permit retry. */
  public RetryReceiptResult retryReceipt(RetryReceiptCommand command) {
    return retryReceiptUseCase.handle(command);
  }

  /** Returns an ownership-filtered cursor page without waiting for asynchronous projections. */
  public ListReceiptsResult listReceipts(ListReceiptsQuery query) {
    return listReceiptsUseCase.handle(query);
  }

  /** Loads an ownership-filtered receipt view from the authoritative receipt state. */
  public ReceiptDetailResult getReceipt(GetReceiptQuery query) {
    return getReceiptUseCase.handle(query);
  }

  /** Loads the current editable draft and optimistic version for an owned receipt. */
  public ReceiptDraftResult getDraft(GetDraftQuery query) {
    return getDraftUseCase.handle(query);
  }

  /** Issues short-lived preview access when the owned receipt has previewable content. */
  public PreviewResult getPreview(GetPreviewQuery query) {
    return getPreviewUseCase.handle(query);
  }

  /** Validates a scoped preview token before returning private receipt bytes. */
  public PreviewContentResult loadPreviewContent(UUID receiptId, String previewToken) {
    return getPreviewUseCase.loadContent(receiptId, previewToken);
  }

  /** Applies user corrections only when the caller's expected draft version still matches. */
  public ReceiptDraftResult updateDraft(UpdateDraftCommand command) {
    return updateDraftUseCase.handle(command);
  }

  /**
   * Confirms a locked draft idempotently and creates its ledger transaction in the same command
   * flow.
   */
  public ReceiptConfirmResult confirmDraft(ConfirmDraftCommand command) {
    return confirmDraftUseCase.handle(command);
  }

  /** Runs one queued OCR attempt; duplicate or non-queued deliveries are ignored safely. */
  public void processQueuedJob(UUID jobId) {
    processQueuedJobUseCase.handle(jobId);
  }

  /** Removes retained raw audit payload references older than the supplied cutoff. */
  public int cleanupRawPayloads(OffsetDateTime cutoff) {
    return cleanupRawPayloadsUseCase.handle(cutoff);
  }

  /** Fails upload and processing work whose configured deadlines have elapsed. */
  public int failTimedOutJobs() {
    return failTimedOutJobsUseCase.handle();
  }

  /** Declares metadata for an upload session before binary transfer begins. */
  public record RegisterUploadCommand(
      UUID userId, String fileName, String contentType, long sizeBytes) {}

  /** Returns the registered receipt identity, upload instruction and registration expiry. */
  public record RegisterUploadResult(
      UUID receiptId,
      String receiptStatus,
      UploadInstructionResult upload,
      OffsetDateTime expiresAt) {}

  /** Transport-neutral instruction describing where and how the client uploads receipt bytes. */
  public record UploadInstructionResult(String method, String url, String contentType) {}

  /** Carries binary content for a previously registered, user-owned receipt. */
  public record UploadBinaryCommand(
      UUID userId, UUID receiptId, String fileName, String contentType, byte[] bytes) {}

  /** Reports the receipt state after the binary and queued job have been persisted. */
  public record UploadBinaryResult(
      UUID receiptId, String receiptStatus, String processingStage, OffsetDateTime uploadedAt) {}

  /** Identifies an owned failed receipt for which a new processing attempt is requested. */
  public record RetryReceiptCommand(UUID userId, UUID receiptId) {}

  /** Reports the newly allocated job and attempt number after retry scheduling. */
  public record RetryReceiptResult(
      UUID receiptId, String receiptStatus, String processingStage, UUID jobId, int attemptNo) {}

  /** Defines ownership, optional state filtering and cursor pagination for receipt history. */
  public record ListReceiptsQuery(UUID userId, String status, String cursor, Integer limit) {}

  /** Contains one receipt page and an opaque cursor for the next page when available. */
  public record ListReceiptsResult(List<ReceiptListItemResult> items, String nextCursor) {}

  /** Compact receipt history projection including preview access and retry eligibility. */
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

  /** Client-visible, machine-readable warning that does not fail receipt processing. */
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

  /** Latest processing-attempt state and audit attribution shown with a receipt. */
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

  /** Identifies the OCR and parser implementations that produced persisted receipt data. */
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

  /** Normalized line item exchanged at the application boundary. */
  public record DraftItemResult(
      String name, BigDecimal qty, BigDecimal unitPrice, BigDecimal amount) {}

  /** Replaces editable draft fields when the expected optimistic version is current. */
  public record UpdateDraftCommand(
      UUID userId,
      UUID draftId,
      Long expectedVersion,
      String merchantName,
      LocalDate purchasedAt,
      String currency,
      BigDecimal subtotal,
      BigDecimal tax,
      BigDecimal total,
      UUID categoryId,
      List<DraftItemResult> items) {}

  /**
   * Requests idempotent conversion of a reviewed draft into a ledger transaction, optionally
   * overriding category, note and transaction date.
   */
  public record ConfirmDraftCommand(
      UUID userId,
      UUID draftId,
      String idempotencyKey,
      Long expectedDraftVersion,
      UUID accountId,
      UUID categoryId,
      String noteTemplate,
      LocalDate txnDateOverride) {}

  /** Identifies the transaction and final receipt state produced by confirmation. */
  public record ReceiptConfirmResult(
      UUID draftId, UUID transactionId, UUID receiptId, String receiptStatus) {}

  /** Identifies an owned receipt for which preview access should be issued. */
  public record GetPreviewQuery(UUID userId, UUID receiptId) {}

  /** Private preview payload returned only after scoped token validation. */
  public record PreviewContentResult(byte[] bytes, String contentType, String fileName) {}
}
