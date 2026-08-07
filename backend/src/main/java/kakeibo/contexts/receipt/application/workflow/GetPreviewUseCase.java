package kakeibo.contexts.receipt.application.workflow;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_PREVIEW_ACCESS_DENIED;

import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.GetPreviewQuery;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.PreviewContentResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.PreviewResult;
import kakeibo.contexts.receipt.application.port.ReceiptPreviewTokenPort.PreviewClaims;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Issues and redeems scoped access to private receipt preview content. */
@Component
@RequiredArgsConstructor
public class GetPreviewUseCase {

  private final ReceiptOcrUseCaseSupport support;

  /**
   * Creates short-lived preview access after checking receipt ownership and object availability.
   */
  @Transactional(readOnly = true)
  public PreviewResult handle(GetPreviewQuery query) {
    ReceiptSession session =
        support
            .receiptSessions()
            .findOwned(query.receiptId(), query.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    PreviewResult preview =
        support.buildPreview(session, java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC));
    if (preview == null) {
      throw new ConflictException(ERROR_PREVIEW_ACCESS_DENIED);
    }
    return preview;
  }

  /**
   * Returns private receipt bytes only when the token is valid for both the requested receipt and
   * its owner.
   */
  @Transactional(readOnly = true)
  public PreviewContentResult loadContent(UUID receiptId, String previewToken) {
    PreviewClaims claims = support.previewTokens().parse(previewToken);
    if (!receiptId.equals(claims.receiptId())) {
      throw new IllegalArgumentException(ERROR_PREVIEW_ACCESS_DENIED);
    }
    ReceiptSession session =
        support
            .receiptSessions()
            .findOwned(receiptId, claims.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    if (session.getObjectKey() == null || !support.objectStorage().exists(session.getObjectKey())) {
      throw new NotFoundException("Preview not found");
    }
    return new PreviewContentResult(
        support.objectStorage().read(session.getObjectKey()),
        session.getOriginalContentType(),
        session.getOriginalFileName());
  }
}
