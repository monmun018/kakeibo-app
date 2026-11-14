package kakeibo.contexts.receipt.infrastructure.persistence;

import kakeibo.contexts.receipt.domain.model.ReceiptConfirmRequest;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftCorrection;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import org.springframework.stereotype.Component;

/**
 * Maps framework-free receipt state to existing JPA entities without adding a stored-record layer.
 */
@Component
public class ReceiptPersistenceMapper {

    /** Reconstructs a receipt session with every persisted workflow and audit field. */
    public ReceiptSession toModel(ReceiptSessionEntity entity) {
        ReceiptSession model = new ReceiptSession();
        model.setId(entity.getId());
        model.setUserId(entity.getUserId());
        model.setReceiptStatus(entity.getReceiptStatus());
        model.setProcessingStage(entity.getProcessingStage());
        model.setOriginalFileName(entity.getOriginalFileName());
        model.setOriginalContentType(entity.getOriginalContentType());
        model.setOriginalSizeBytes(entity.getOriginalSizeBytes());
        model.setObjectKey(entity.getObjectKey());
        model.setPreviewObjectKey(entity.getPreviewObjectKey());
        model.setMerchantPreview(entity.getMerchantPreview());
        model.setTotalPreview(entity.getTotalPreview());
        model.setCurrencyPreview(entity.getCurrencyPreview());
        model.setOcrProvider(entity.getOcrProvider());
        model.setOcrEngine(entity.getOcrEngine());
        model.setParserProvider(entity.getParserProvider());
        model.setParserModel(entity.getParserModel());
        model.setParserPromptVersion(entity.getParserPromptVersion());
        model.setErrorCode(entity.getErrorCode());
        model.setErrorMessage(entity.getErrorMessage());
        model.setRetryable(entity.isRetryable());
        model.setRegistrationAt(entity.getRegistrationAt());
        model.setUploadedAt(entity.getUploadedAt());
        model.setProcessingStartedAt(entity.getProcessingStartedAt());
        model.setCompletedAt(entity.getCompletedAt());
        model.setConfirmedAt(entity.getConfirmedAt());
        model.setConfirmedTransactionId(entity.getConfirmedTransactionId());
        model.setAwaitingUploadExpiresAt(entity.getAwaitingUploadExpiresAt());
        model.setLastStageUpdatedAt(entity.getLastStageUpdatedAt());
        model.setCreatedAt(entity.getCreatedAt());
        model.setUpdatedAt(entity.getUpdatedAt());
        return model;
    }

    /** Copies receipt state onto a caller-selected new or managed entity instance. */
    public ReceiptSessionEntity updateEntity(ReceiptSession model, ReceiptSessionEntity entity) {
        entity.setId(model.getId());
        entity.setUserId(model.getUserId());
        entity.setReceiptStatus(model.getReceiptStatus());
        entity.setProcessingStage(model.getProcessingStage());
        entity.setOriginalFileName(model.getOriginalFileName());
        entity.setOriginalContentType(model.getOriginalContentType());
        entity.setOriginalSizeBytes(model.getOriginalSizeBytes());
        entity.setObjectKey(model.getObjectKey());
        entity.setPreviewObjectKey(model.getPreviewObjectKey());
        entity.setMerchantPreview(model.getMerchantPreview());
        entity.setTotalPreview(model.getTotalPreview());
        entity.setCurrencyPreview(model.getCurrencyPreview());
        entity.setOcrProvider(model.getOcrProvider());
        entity.setOcrEngine(model.getOcrEngine());
        entity.setParserProvider(model.getParserProvider());
        entity.setParserModel(model.getParserModel());
        entity.setParserPromptVersion(model.getParserPromptVersion());
        entity.setErrorCode(model.getErrorCode());
        entity.setErrorMessage(model.getErrorMessage());
        entity.setRetryable(model.isRetryable());
        entity.setRegistrationAt(model.getRegistrationAt());
        entity.setUploadedAt(model.getUploadedAt());
        entity.setProcessingStartedAt(model.getProcessingStartedAt());
        entity.setCompletedAt(model.getCompletedAt());
        entity.setConfirmedAt(model.getConfirmedAt());
        entity.setConfirmedTransactionId(model.getConfirmedTransactionId());
        entity.setAwaitingUploadExpiresAt(model.getAwaitingUploadExpiresAt());
        entity.setLastStageUpdatedAt(model.getLastStageUpdatedAt());
        entity.setCreatedAt(model.getCreatedAt());
        entity.setUpdatedAt(model.getUpdatedAt());
        return entity;
    }

    /** Reconstructs a processing attempt and its owning receipt state. */
    public ReceiptProcessingJob toModel(ReceiptProcessingJobEntity entity) {
        ReceiptProcessingJob model = new ReceiptProcessingJob();
        model.setId(entity.getId());
        model.setReceipt(toModel(entity.getReceipt()));
        model.setJobStatus(entity.getJobStatus());
        model.setStage(entity.getStage());
        model.setAttemptNo(entity.getAttemptNo());
        model.setStageAttempt(entity.getStageAttempt());
        model.setQueueMessageId(entity.getQueueMessageId());
        model.setOcrProvider(entity.getOcrProvider());
        model.setOcrEngine(entity.getOcrEngine());
        model.setParserProvider(entity.getParserProvider());
        model.setParserModel(entity.getParserModel());
        model.setParserPromptVersion(entity.getParserPromptVersion());
        model.setErrorCode(entity.getErrorCode());
        model.setErrorMessage(entity.getErrorMessage());
        model.setRetryable(entity.isRetryable());
        model.setQueuedAt(entity.getQueuedAt());
        model.setStartedAt(entity.getStartedAt());
        model.setFinishedAt(entity.getFinishedAt());
        model.setLastHeartbeatAt(entity.getLastHeartbeatAt());
        model.setCreatedAt(entity.getCreatedAt());
        model.setUpdatedAt(entity.getUpdatedAt());
        return model;
    }

    /** Copies job state while attaching the managed receipt association supplied by the adapter. */
    public ReceiptProcessingJobEntity updateEntity(
            ReceiptProcessingJob model, ReceiptProcessingJobEntity entity, ReceiptSessionEntity receipt) {
        entity.setId(model.getId());
        entity.setReceipt(receipt);
        entity.setJobStatus(model.getJobStatus());
        entity.setStage(model.getStage());
        entity.setAttemptNo(model.getAttemptNo());
        entity.setStageAttempt(model.getStageAttempt());
        entity.setQueueMessageId(model.getQueueMessageId());
        entity.setOcrProvider(model.getOcrProvider());
        entity.setOcrEngine(model.getOcrEngine());
        entity.setParserProvider(model.getParserProvider());
        entity.setParserModel(model.getParserModel());
        entity.setParserPromptVersion(model.getParserPromptVersion());
        entity.setErrorCode(model.getErrorCode());
        entity.setErrorMessage(model.getErrorMessage());
        entity.setRetryable(model.isRetryable());
        entity.setQueuedAt(model.getQueuedAt());
        entity.setStartedAt(model.getStartedAt());
        entity.setFinishedAt(model.getFinishedAt());
        entity.setLastHeartbeatAt(model.getLastHeartbeatAt());
        entity.setCreatedAt(model.getCreatedAt());
        entity.setUpdatedAt(model.getUpdatedAt());
        return entity;
    }

    /** Reconstructs an editable draft, including optimistic version and raw audit references. */
    public ReceiptDraft toModel(ReceiptDraftEntity entity) {
        ReceiptDraft model = ReceiptEntityMapper.toDomain(entity);
        if (entity.getReceipt() != null) {
            model.setReceipt(toModel(entity.getReceipt()));
        }
        model.setSubtotal(entity.getSubtotal());
        model.setTax(entity.getTax());
        model.setConfidenceScore(entity.getConfidenceScore());
        model.setOcrProvider(entity.getOcrProvider());
        model.setOcrEngine(entity.getOcrEngine());
        model.setParserProvider(entity.getParserProvider());
        model.setParserModel(entity.getParserModel());
        model.setParserPromptVersion(entity.getParserPromptVersion());
        model.setRawOcrTextRef(entity.getRawOcrTextRef());
        model.setRawAiOutputRef(entity.getRawAiOutputRef());
        model.setItemsJson(entity.getItemsJson());
        return model;
    }

    /** Copies draft state while preserving the managed entity selected by the persistence adapter. */
    public ReceiptDraftEntity updateEntity(
            ReceiptDraft model, ReceiptDraftEntity entity, ReceiptSessionEntity receipt) {
        ReceiptDraftEntity converted = ReceiptEntityMapper.toEntity(model);
        if (entity != null && entity.getVersion() != null) {
            converted.setVersion(entity.getVersion());
        } else {
            converted.setVersion(model.getVersion());
        }
        converted.setReceipt(receipt);
        converted.setSubtotal(model.getSubtotal());
        converted.setTax(model.getTax());
        converted.setConfidenceScore(model.getConfidenceScore());
        converted.setOcrProvider(model.getOcrProvider());
        converted.setOcrEngine(model.getOcrEngine());
        converted.setParserProvider(model.getParserProvider());
        converted.setParserModel(model.getParserModel());
        converted.setParserPromptVersion(model.getParserPromptVersion());
        converted.setRawOcrTextRef(model.getRawOcrTextRef());
        converted.setRawAiOutputRef(model.getRawAiOutputRef());
        converted.setItemsJson(model.getItemsJson());
        return converted;
    }

    /** Reconstructs correction history with its source/target versions and owned associations. */
    public ReceiptDraftCorrection toModel(ReceiptDraftCorrectionEntity entity) {
        ReceiptDraftCorrection model = new ReceiptDraftCorrection();
        model.setId(entity.getId());
        model.setDraft(toModel(entity.getDraft()));
        model.setReceipt(toModel(entity.getReceipt()));
        model.setUserId(entity.getUserId());
        model.setSourceVersion(entity.getSourceVersion());
        model.setTargetVersion(entity.getTargetVersion());
        model.setStatus(entity.getStatus());
        model.setCorrectionsJson(entity.getCorrectionsJson());
        model.setCreatedAt(entity.getCreatedAt());
        model.setConfirmedAt(entity.getConfirmedAt());
        return model;
    }

    /** Copies correction state onto managed draft and receipt associations. */
    public ReceiptDraftCorrectionEntity updateEntity(
            ReceiptDraftCorrection model,
            ReceiptDraftCorrectionEntity entity,
            ReceiptDraftEntity draft,
            ReceiptSessionEntity receipt) {
        entity.setId(model.getId());
        entity.setDraft(draft);
        entity.setReceipt(receipt);
        entity.setUserId(model.getUserId());
        entity.setSourceVersion(model.getSourceVersion());
        entity.setTargetVersion(model.getTargetVersion());
        entity.setStatus(model.getStatus());
        entity.setCorrectionsJson(model.getCorrectionsJson());
        entity.setCreatedAt(model.getCreatedAt());
        entity.setConfirmedAt(model.getConfirmedAt());
        return entity;
    }

    /** Reconstructs the durable idempotency request and its stored response state. */
    public ReceiptConfirmRequest toModel(ReceiptConfirmRequestEntity entity) {
        ReceiptConfirmRequest model = new ReceiptConfirmRequest();
        model.setId(entity.getId());
        model.setDraft(toModel(entity.getDraft()));
        model.setReceipt(toModel(entity.getReceipt()));
        model.setUserId(entity.getUserId());
        model.setIdempotencyKey(entity.getIdempotencyKey());
        model.setRequestHash(entity.getRequestHash());
        model.setStatus(entity.getStatus());
        model.setTransactionId(entity.getTransactionId());
        model.setResponseJson(entity.getResponseJson());
        model.setCreatedAt(entity.getCreatedAt());
        model.setUpdatedAt(entity.getUpdatedAt());
        return model;
    }

    /** Copies confirmation state onto managed draft and receipt associations. */
    public ReceiptConfirmRequestEntity updateEntity(
            ReceiptConfirmRequest model,
            ReceiptConfirmRequestEntity entity,
            ReceiptDraftEntity draft,
            ReceiptSessionEntity receipt) {
        entity.setId(model.getId());
        entity.setDraft(draft);
        entity.setReceipt(receipt);
        entity.setUserId(model.getUserId());
        entity.setIdempotencyKey(model.getIdempotencyKey());
        entity.setRequestHash(model.getRequestHash());
        entity.setStatus(model.getStatus());
        entity.setTransactionId(model.getTransactionId());
        entity.setResponseJson(model.getResponseJson());
        entity.setCreatedAt(model.getCreatedAt());
        entity.setUpdatedAt(model.getUpdatedAt());
        return entity;
    }
}
