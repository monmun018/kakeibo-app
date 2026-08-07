package kakeibo.contexts.receipt.application.workflow;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_DRAFT_VERSION_CONFLICT;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Locale;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptDraftResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.UpdateDraftCommand;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Applies user corrections to a reviewable receipt draft with optimistic concurrency control. */
@Component
@RequiredArgsConstructor
public class UpdateDraftUseCase {

  private final ReceiptOcrUseCaseSupport support;

  /**
   * Locks the owned draft, rejects stale expected versions, validates changed fields, and records
   * an auditable correction set after the versioned write succeeds.
   */
  @Transactional
  public ReceiptDraftResult handle(UpdateDraftCommand command) {
    ReceiptDraft draft =
        support
            .receiptDrafts()
            .findForUpdate(command.draftId(), command.userId())
            .orElseThrow(() -> new NotFoundException("Draft not found"));
    ReceiptSession session = draft.getReceipt();
    if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())) {
      throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
    }
    long sourceVersion = support.versionOf(draft);
    if (sourceVersion != command.expectedVersion()) {
      throw new ConflictException(ERROR_DRAFT_VERSION_CONFLICT);
    }
    ReceiptOcrUseCaseSupport.DraftSnapshot before = support.snapshotDraft(draft);

    if (command.merchantName() != null) {
      draft.setMerchantName(support.trimToNull(command.merchantName(), 160));
    }
    if (command.purchasedAt() != null) {
      draft.setPurchasedAt(command.purchasedAt());
    }
    if (command.currency() != null && !command.currency().isBlank()) {
      draft.setCurrency(command.currency().trim().toUpperCase(Locale.ROOT));
    }
    if (command.subtotal() != null) {
      draft.setSubtotal(support.nonNegative("subtotal", command.subtotal()));
    }
    if (command.tax() != null) {
      draft.setTax(support.nonNegative("tax", command.tax()));
    }
    if (command.total() != null) {
      draft.setTotal(support.nonNegative("total", command.total()));
    }
    if (command.categoryId() != null) {
      support.categories().requireOwned(command.userId(), command.categoryId());
      draft.setCategoryId(command.categoryId());
    }
    if (command.items() != null) {
      draft.setItemsJson(support.writeJson(command.items()));
    }
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    draft.setUpdatedAt(now);
    draft = support.receiptDrafts().saveAndFlush(draft);
    support.recordDraftCorrections(draft, before, sourceVersion, now);
    session.setMerchantPreview(draft.getMerchantName());
    session.setTotalPreview(draft.getTotal());
    session.setCurrencyPreview(draft.getCurrency());
    session.setUpdatedAt(now);
    support.receiptSessions().save(session);
    return support.toDraftResult(draft);
  }
}
