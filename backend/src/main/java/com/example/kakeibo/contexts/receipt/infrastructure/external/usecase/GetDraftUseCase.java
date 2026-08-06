package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_DRAFT_NOT_READY;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_CONFIRMED;
import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_READY_FOR_REVIEW;

import com.example.kakeibo.api.error.ConflictException;
import com.example.kakeibo.api.error.NotFoundException;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.GetDraftQuery;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptDraftResult;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class GetDraftUseCase {

  private final ReceiptOcrUseCaseSupport support;

  @Transactional(readOnly = true)
  public ReceiptDraftResult handle(GetDraftQuery query) {
    ReceiptSessionEntity session =
        support
            .receiptSessionRepository()
            .findByIdAndUser_Id(query.receiptId(), query.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    if (!STATUS_READY_FOR_REVIEW.equals(session.getReceiptStatus())
        && !STATUS_CONFIRMED.equals(session.getReceiptStatus())) {
      throw new ConflictException(ERROR_DRAFT_NOT_READY);
    }
    ReceiptDraftEntity draft =
        support
            .receiptDraftRepository()
            .findByReceipt_Id(session.getId())
            .orElseThrow(() -> new NotFoundException("Draft not found"));
    return support.toDraftResult(draft);
  }
}
