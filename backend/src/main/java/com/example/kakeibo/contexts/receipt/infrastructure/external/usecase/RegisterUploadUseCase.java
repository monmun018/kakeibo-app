package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import static com.example.kakeibo.contexts.receipt.infrastructure.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;

import com.example.kakeibo.contexts.identity.infrastructure.persistence.UserEntity;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.RegisterUploadCommand;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.RegisterUploadResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.UploadInstructionResult;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class RegisterUploadUseCase {

    private final ReceiptOcrUseCaseSupport support;

    @Transactional
    public RegisterUploadResult handle(RegisterUploadCommand command) {
        support.validateDeclaredFile(command.contentType(), command.sizeBytes());
        UserEntity user = support.findUser(command.userId());
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);

        ReceiptSessionEntity session = new ReceiptSessionEntity();
        session.setUser(user);
        session.setReceiptStatus(STATUS_AWAITING_UPLOAD);
        session.setProcessingStage(null);
        session.setOriginalFileName(support.trimToNull(command.fileName(), 200));
        session.setOriginalContentType(support.normalizeContentType(command.contentType()));
        session.setOriginalSizeBytes(command.sizeBytes());
        session.setRetryable(false);
        session.setRegistrationAt(now);
        session.setAwaitingUploadExpiresAt(now.plusMinutes(support.properties().getAwaitingUploadTtlMinutes()));
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        session = support.receiptSessionRepository().save(session);

        return new RegisterUploadResult(
                session.getId(),
                session.getReceiptStatus(),
                new UploadInstructionResult("POST", "/receipts/" + session.getId() + "/binary", "multipart/form-data"),
                session.getAwaitingUploadExpiresAt());
    }
}
