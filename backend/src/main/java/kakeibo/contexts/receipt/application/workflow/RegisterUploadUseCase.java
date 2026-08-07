package kakeibo.contexts.receipt.application.workflow;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.RegisterUploadCommand;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.RegisterUploadResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.UploadInstructionResult;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Registers validated receipt metadata before any binary data is accepted. */
@Component
@RequiredArgsConstructor
public class RegisterUploadUseCase {

  private final ReceiptOcrUseCaseSupport support;

  /** Creates an expiring, user-owned upload session and returns its binary upload instruction. */
  @Transactional
  public RegisterUploadResult handle(RegisterUploadCommand command) {
    support.validateDeclaredFile(command.contentType(), command.sizeBytes());
    support.requireUser(command.userId());
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

    ReceiptSession session = new ReceiptSession();
    session.setUserId(command.userId());
    session.setReceiptStatus(STATUS_AWAITING_UPLOAD);
    session.setProcessingStage(null);
    session.setOriginalFileName(support.trimToNull(command.fileName(), 200));
    session.setOriginalContentType(support.normalizeContentType(command.contentType()));
    session.setOriginalSizeBytes(command.sizeBytes());
    session.setRetryable(false);
    session.setRegistrationAt(now);
    session.setAwaitingUploadExpiresAt(
        now.plusMinutes(support.configuration().awaitingUploadTtlMinutes()));
    session.setCreatedAt(now);
    session.setUpdatedAt(now);
    session = support.receiptSessions().save(session);

    return new RegisterUploadResult(
        session.getId(),
        session.getReceiptStatus(),
        new UploadInstructionResult(
            "POST", "/receipts/" + session.getId() + "/binary", "multipart/form-data"),
        session.getAwaitingUploadExpiresAt());
  }
}
