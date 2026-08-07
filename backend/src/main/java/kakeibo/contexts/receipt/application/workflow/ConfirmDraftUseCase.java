package kakeibo.contexts.receipt.application.workflow;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.CONFIRM_STARTED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.CONFIRM_SUCCEEDED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.DRAFT_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_DRAFT_VERSION_CONFLICT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_IDEMPOTENCY_KEY_CONFLICT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.ledger.transaction.application.CanonicalTransactionApplicationService;
import kakeibo.contexts.ledger.transaction.application.port.TransactionAccountPort.AccountRef;
import kakeibo.contexts.ledger.transaction.application.port.TransactionCategoryPort.OwnedCategory;
import kakeibo.contexts.ledger.transaction.domain.ReadTransactionType;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ConfirmDraftCommand;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptConfirmResult;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ObservationHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.ScopeHandle;
import kakeibo.contexts.receipt.application.port.ReceiptMetricsPort.TimerHandle;
import kakeibo.contexts.receipt.domain.model.ReceiptConfirmRequest;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;

/** Converts a reviewed receipt draft into exactly one ledger transaction per idempotency key. */
@Component
@RequiredArgsConstructor
public class ConfirmDraftUseCase {

  private final ReceiptOcrUseCaseSupport support;

  /**
   * Locks the idempotency request and draft, validates ownership/version, then commits the ledger
   * transaction and confirmation state in one transaction. Replays return the stored result only
   * when the request hash is unchanged.
   */
  @Transactional
  public ReceiptConfirmResult handle(ConfirmDraftCommand command) {
    TimerHandle confirmSample = support.metrics().startTimer();
    ObservationHandle observation =
        support.metrics().openConfirmObservation(null, command.draftId());
    observation.start();
    try (ScopeHandle ignored = observation.openScope()) {
      String idempotencyKey = support.normalizeIdempotencyKey(command.idempotencyKey());
      String requestHash = support.buildRequestHash(command);

      Optional<ReceiptConfirmRequest> existing =
          support.receiptConfirmations().findForUpdate(command.userId(), idempotencyKey);
      if (existing.isPresent()) {
        ReceiptConfirmRequest request = existing.get();
        if (!requestHash.equals(request.getRequestHash())) {
          throw new ConflictException(ERROR_IDEMPOTENCY_KEY_CONFLICT);
        }
        if (CONFIRM_SUCCEEDED.equals(request.getStatus()) && request.getResponseJson() != null) {
          return support.readJson(
              request.getResponseJson(), new TypeReference<ReceiptConfirmResult>() {}, null);
        }
      }

      ReceiptDraft draft =
          support
              .receiptDrafts()
              .findForUpdate(command.draftId(), command.userId())
              .orElseThrow(() -> new NotFoundException("Draft not found"));
      ReceiptSession session = draft.getReceipt();
      observation.addHighCardinality("receipt_id", session.getId().toString());
      if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())) {
        throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
      }
      if (!support.versionOf(draft).equals(command.expectedDraftVersion())) {
        throw new ConflictException(ERROR_DRAFT_VERSION_CONFLICT);
      }

      ReceiptConfirmRequest confirmRequest =
          existing.orElseGet(
              () -> {
                ReceiptConfirmRequest created = new ReceiptConfirmRequest();
                created.setDraft(draft);
                created.setReceipt(session);
                created.setUserId(session.getUserId());
                created.setIdempotencyKey(idempotencyKey);
                created.setRequestHash(requestHash);
                created.setStatus(CONFIRM_STARTED);
                OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
                created.setCreatedAt(now);
                created.setUpdatedAt(now);
                try {
                  return support.receiptConfirmations().save(created);
                } catch (DataIntegrityViolationException ex) {
                  return support
                      .receiptConfirmations()
                      .findForUpdate(command.userId(), idempotencyKey)
                      .orElseThrow(() -> ex);
                }
              });

      if (!requestHash.equals(confirmRequest.getRequestHash())) {
        throw new ConflictException(ERROR_IDEMPOTENCY_KEY_CONFLICT);
      }
      if (CONFIRM_SUCCEEDED.equals(confirmRequest.getStatus())
          && confirmRequest.getResponseJson() != null) {
        return support.readJson(
            confirmRequest.getResponseJson(), new TypeReference<ReceiptConfirmResult>() {}, null);
      }
      if (session.getConfirmedTransactionId() != null) {
        throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
      }

      AccountRef account =
          support
              .accounts()
              .requireOwned(command.userId(), command.accountId(), "Account not found");
      OwnedCategory category =
          support.resolveCategory(command.userId(), command.categoryId(), draft.getCategoryId());
      if (draft.getTotal() == null || draft.getTotal().compareTo(BigDecimal.ZERO) <= 0) {
        throw new IllegalArgumentException("Draft total must be greater than zero before confirm");
      }

      BigDecimal finalAmount = draft.getTotal().abs();
      ReadTransactionType transactionType = ReadTransactionType.INCOME;
      if (category == null || !"INCOME".equalsIgnoreCase(category.type().value())) {
        transactionType = ReadTransactionType.EXPENSE;
      }

      LocalDate txnDate =
          command.txnDateOverride() != null
              ? command.txnDateOverride()
              : draft.getPurchasedAt() != null
                  ? draft.getPurchasedAt()
                  : LocalDate.now(ZoneOffset.UTC);
      String note = support.renderNote(command.noteTemplate(), draft);
      OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

      UUID transactionId =
          support
              .canonicalTransactionApplicationService()
              .create(
                  new CanonicalTransactionApplicationService.TransactionCreateCommand(
                      command.userId(),
                      account.id(),
                      null,
                      category != null ? category.id() : null,
                      transactionType,
                      finalAmount,
                      account.currency(),
                      txnDate,
                      draft.getMerchantName(),
                      note,
                      "posted",
                      false,
                      null,
                      now,
                      new CanonicalTransactionApplicationService.SourceMetadataCommand(
                          "receipt",
                          "receipt_ocr",
                          null,
                          session.getId().toString(),
                          null,
                          null,
                          null,
                          draft.getId().toString(),
                          session.getId() + ":" + draft.getId(),
                          null,
                          now,
                          now)));
      session.setReceiptStatus(STATUS_CONFIRMED);
      session.setConfirmedAt(now);
      session.setConfirmedTransactionId(transactionId);
      session.setUpdatedAt(now);
      support.receiptSessions().save(session);

      draft.setDraftStatus(DRAFT_CONFIRMED);
      draft.setUpdatedAt(now);
      support.receiptDrafts().save(draft);
      support.receiptDrafts().updateCorrectionStatus(draft.getId(), "RECORDED", "CONFIRMED", now);

      support.monthlyReportSnapshotService().rebuildMonth(command.userId(), txnDate);

      ReceiptConfirmResult response =
          new ReceiptConfirmResult(draft.getId(), transactionId, session.getId(), STATUS_CONFIRMED);
      confirmRequest.setStatus(CONFIRM_SUCCEEDED);
      confirmRequest.setTransactionId(transactionId);
      confirmRequest.setResponseJson(support.writeJson(response));
      confirmRequest.setUpdatedAt(now);
      support.receiptConfirmations().save(confirmRequest);
      return response;
    } finally {
      support.metrics().recordConfirmDuration(confirmSample);
      observation.stop();
    }
  }
}
