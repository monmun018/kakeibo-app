package kakeibo.contexts.receipt.workflow;

import static kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.ERROR_PREVIEW_ACCESS_DENIED;

import io.jsonwebtoken.Claims;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.GetPreviewQuery;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.PreviewContentResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.PreviewResult;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class GetPreviewUseCase {

  private final ReceiptOcrUseCaseSupport support;

  @Transactional(readOnly = true)
  public PreviewResult handle(GetPreviewQuery query) {
    ReceiptSessionEntity session =
        support
            .receiptSessionRepository()
            .findByIdAndUserId(query.receiptId(), query.userId())
            .orElseThrow(() -> new NotFoundException("Receipt not found"));
    PreviewResult preview =
        support.buildPreview(session, java.time.OffsetDateTime.now(java.time.ZoneOffset.UTC));
    if (preview == null) {
      throw new ConflictException(ERROR_PREVIEW_ACCESS_DENIED);
    }
    return preview;
  }

  @Transactional(readOnly = true)
  public PreviewContentResult loadContent(UUID receiptId, String previewToken) {
    Claims claims = support.jwtService().parseReceiptPreviewClaims(previewToken);
    UUID userId = UUID.fromString(claims.getSubject());
    UUID tokenReceiptId = UUID.fromString(claims.get("rid", String.class));
    if (!receiptId.equals(tokenReceiptId)) {
      throw new IllegalArgumentException(ERROR_PREVIEW_ACCESS_DENIED);
    }
    ReceiptSessionEntity session =
        support
            .receiptSessionRepository()
            .findByIdAndUserId(receiptId, userId)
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
