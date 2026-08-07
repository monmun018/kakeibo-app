package kakeibo.contexts.receipt.application.workflow;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_DRAFT_NOT_READY;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_CONFIRMED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.GetDraftQuery;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptDraftResult;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Loads the authoritative draft only when its owned receipt has reached a reviewable state. */
@Component
@RequiredArgsConstructor
public class GetDraftUseCase {

  private final ReceiptOcrUseCaseSupport support;

  /** Returns the current draft and optimistic version after ownership and state checks. */
  @Transactional(readOnly = true)
  public ReceiptDraftResult handle(GetDraftQuery query) {
    ReceiptSession session =
        support
            .receiptSessions()
            .findOwned(query.receiptId(), query.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())
        && !STATUS_CONFIRMED.equals(session.getReceiptStatus())) {
      throw new ConflictException(ERROR_DRAFT_NOT_READY);
    }
    ReceiptDraft draft =
        support
            .receiptDrafts()
            .findByReceiptId(session.getId())
            .orElseThrow(() -> new NotFoundException("Draft not found"));
    return support.toDraftResult(draft);
  }
}
