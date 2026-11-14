package kakeibo.contexts.receipt.infrastructure.persistence;

import kakeibo.contexts.receipt.domain.model.Receipt;
import kakeibo.contexts.receipt.domain.model.ReceiptAsset;
import kakeibo.contexts.receipt.domain.model.ReceiptCommand;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftItem;
import kakeibo.contexts.receipt.domain.model.ReceiptDraftRevision;
import kakeibo.contexts.receipt.domain.model.ReceiptEvent;
import kakeibo.contexts.receipt.domain.model.ReceiptEventCursor;
import kakeibo.contexts.receipt.domain.model.ReceiptEvidence;
import kakeibo.contexts.receipt.domain.model.ReceiptExtraction;
import kakeibo.contexts.receipt.domain.model.ReceiptPage;
import kakeibo.contexts.receipt.domain.model.ReceiptPosting;
import kakeibo.contexts.receipt.domain.model.ReceiptRun;
import kakeibo.contexts.receipt.domain.model.ReceiptUploadIntent;

/** Maps bidirectional state between pure domain models and JPA persistence entities. */
public final class ReceiptEntityMapper {

    private ReceiptEntityMapper() {}

    // --- Receipt ---
    public static Receipt toDomain(ReceiptEntity entity) {
        if (entity == null) return null;
        Receipt domain = new Receipt();
        domain.setId(entity.getId());
        domain.setOwnerId(entity.getOwnerId());
        domain.setState(entity.getState());
        domain.setVersion(entity.getVersion());
        domain.setExpectedAssetCount(entity.getExpectedAssetCount());
        domain.setActiveRunId(entity.getActiveRunId());
        domain.setCurrentDraftId(entity.getCurrentDraftId());
        domain.setMerchantSummary(entity.getMerchantSummary());
        domain.setTotalSummary(entity.getTotalSummary());
        domain.setCurrencySummary(entity.getCurrencySummary());
        domain.setTransactionDateSummary(entity.getTransactionDateSummary());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }

    public static ReceiptEntity toEntity(Receipt domain) {
        if (domain == null) return null;
        ReceiptEntity entity = new ReceiptEntity();
        entity.setId(domain.getId());
        entity.setOwnerId(domain.getOwnerId());
        entity.setState(domain.getState());
        entity.setVersion(domain.getVersion());
        entity.setExpectedAssetCount(domain.getExpectedAssetCount());
        entity.setActiveRunId(domain.getActiveRunId());
        entity.setCurrentDraftId(domain.getCurrentDraftId());
        entity.setMerchantSummary(domain.getMerchantSummary());
        entity.setTotalSummary(domain.getTotalSummary());
        entity.setCurrencySummary(domain.getCurrencySummary());
        entity.setTransactionDateSummary(domain.getTransactionDateSummary());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public static void copyToEntity(Receipt domain, ReceiptEntity entity) {
        if (domain == null || entity == null) return;
        entity.setOwnerId(domain.getOwnerId());
        entity.setState(domain.getState());
        entity.setExpectedAssetCount(domain.getExpectedAssetCount());
        entity.setActiveRunId(domain.getActiveRunId());
        entity.setCurrentDraftId(domain.getCurrentDraftId());
        entity.setMerchantSummary(domain.getMerchantSummary());
        entity.setTotalSummary(domain.getTotalSummary());
        entity.setCurrencySummary(domain.getCurrencySummary());
        entity.setTransactionDateSummary(domain.getTransactionDateSummary());
        if (domain.getUpdatedAt() != null) {
            entity.setUpdatedAt(domain.getUpdatedAt());
        }
    }

    // --- ReceiptAsset ---
    public static ReceiptAsset toDomain(ReceiptAssetEntity entity) {
        if (entity == null) return null;
        ReceiptAsset domain = new ReceiptAsset();
        domain.setId(entity.getId());
        domain.setReceiptId(entity.getReceiptId());
        domain.setOrdinal(entity.getOrdinal());
        domain.setObjectKey(entity.getObjectKey());
        domain.setSha256Hash(entity.getSha256Hash());
        domain.setMimeType(entity.getMimeType());
        domain.setSizeBytes(entity.getSizeBytes());
        domain.setFileName(entity.getFileName());
        domain.setCreatedAt(entity.getCreatedAt());
        return domain;
    }

    public static ReceiptAssetEntity toEntity(ReceiptAsset domain) {
        if (domain == null) return null;
        ReceiptAssetEntity entity = new ReceiptAssetEntity();
        entity.setId(domain.getId());
        entity.setReceiptId(domain.getReceiptId());
        entity.setOrdinal(domain.getOrdinal());
        entity.setObjectKey(domain.getObjectKey());
        entity.setSha256Hash(domain.getSha256Hash());
        entity.setMimeType(domain.getMimeType());
        entity.setSizeBytes(domain.getSizeBytes());
        entity.setFileName(domain.getFileName());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    // --- ReceiptPage ---
    public static ReceiptPage toDomain(ReceiptPageEntity entity) {
        if (entity == null) return null;
        ReceiptPage domain = new ReceiptPage();
        domain.setId(entity.getId());
        domain.setAssetId(entity.getAssetId());
        domain.setReceiptId(entity.getReceiptId());
        domain.setPageNumber(entity.getPageNumber());
        domain.setReceiptPageOrdinal(entity.getReceiptPageOrdinal());
        domain.setPreviewKey(entity.getPreviewKey());
        domain.setWidth(entity.getWidth());
        domain.setHeight(entity.getHeight());
        domain.setTransformRotation(entity.getTransformRotation());
        domain.setCreatedAt(entity.getCreatedAt());
        return domain;
    }

    public static ReceiptPageEntity toEntity(ReceiptPage domain) {
        if (domain == null) return null;
        ReceiptPageEntity entity = new ReceiptPageEntity();
        entity.setId(domain.getId());
        entity.setAssetId(domain.getAssetId());
        entity.setReceiptId(domain.getReceiptId());
        entity.setPageNumber(domain.getPageNumber());
        entity.setReceiptPageOrdinal(domain.getReceiptPageOrdinal());
        entity.setPreviewKey(domain.getPreviewKey());
        entity.setWidth(domain.getWidth());
        entity.setHeight(domain.getHeight());
        entity.setTransformRotation(domain.getTransformRotation());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    // --- ReceiptRun ---
    public static ReceiptRun toDomain(ReceiptRunEntity entity) {
        if (entity == null) return null;
        ReceiptRun domain = new ReceiptRun();
        domain.setId(entity.getId());
        domain.setReceiptId(entity.getReceiptId());
        domain.setAttempt(entity.getAttempt());
        domain.setState(entity.getState());
        domain.setStage(entity.getStage());
        domain.setLeaseToken(entity.getLeaseToken());
        domain.setLeaseExpiresAt(entity.getLeaseExpiresAt());
        domain.setLastHeartbeatAt(entity.getLastHeartbeatAt());
        domain.setErrorCode(entity.getErrorCode());
        domain.setErrorMessage(entity.getErrorMessage());
        domain.setProviderMetadata(entity.getProviderMetadata());
        domain.setStartedAt(entity.getStartedAt());
        domain.setFinishedAt(entity.getFinishedAt());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }

    public static ReceiptRunEntity toEntity(ReceiptRun domain) {
        if (domain == null) return null;
        ReceiptRunEntity entity = new ReceiptRunEntity();
        entity.setId(domain.getId());
        entity.setReceiptId(domain.getReceiptId());
        entity.setAttempt(domain.getAttempt());
        entity.setState(domain.getState());
        entity.setStage(domain.getStage());
        entity.setLeaseToken(domain.getLeaseToken());
        entity.setLeaseExpiresAt(domain.getLeaseExpiresAt());
        entity.setLastHeartbeatAt(domain.getLastHeartbeatAt());
        entity.setErrorCode(domain.getErrorCode());
        entity.setErrorMessage(domain.getErrorMessage());
        entity.setProviderMetadata(domain.getProviderMetadata());
        entity.setStartedAt(domain.getStartedAt());
        entity.setFinishedAt(domain.getFinishedAt());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public static void copyToEntity(ReceiptRun domain, ReceiptRunEntity entity) {
        if (domain == null || entity == null) return;
        entity.setAttempt(domain.getAttempt());
        entity.setState(domain.getState());
        entity.setStage(domain.getStage());
        entity.setLeaseToken(domain.getLeaseToken());
        entity.setLeaseExpiresAt(domain.getLeaseExpiresAt());
        entity.setLastHeartbeatAt(domain.getLastHeartbeatAt());
        entity.setErrorCode(domain.getErrorCode());
        entity.setErrorMessage(domain.getErrorMessage());
        entity.setProviderMetadata(domain.getProviderMetadata());
        entity.setFinishedAt(domain.getFinishedAt());
        if (domain.getUpdatedAt() != null) {
            entity.setUpdatedAt(domain.getUpdatedAt());
        }
    }

    // --- ReceiptExtraction ---
    public static ReceiptExtraction toDomain(ReceiptExtractionEntity entity) {
        if (entity == null) return null;
        ReceiptExtraction domain = new ReceiptExtraction();
        domain.setId(entity.getId());
        domain.setRunId(entity.getRunId());
        domain.setReceiptId(entity.getReceiptId());
        domain.setSchemaVersion(entity.getSchemaVersion());
        domain.setEngineName(entity.getEngineName());
        domain.setStructuredData(entity.getStructuredData());
        domain.setRawText(entity.getRawText());
        domain.setRawArtifactRef(entity.getRawArtifactRef());
        domain.setCreatedAt(entity.getCreatedAt());
        return domain;
    }

    public static ReceiptExtractionEntity toEntity(ReceiptExtraction domain) {
        if (domain == null) return null;
        ReceiptExtractionEntity entity = new ReceiptExtractionEntity();
        entity.setId(domain.getId());
        entity.setRunId(domain.getRunId());
        entity.setReceiptId(domain.getReceiptId());
        entity.setSchemaVersion(domain.getSchemaVersion());
        entity.setEngineName(domain.getEngineName());
        entity.setStructuredData(domain.getStructuredData());
        entity.setRawText(domain.getRawText());
        entity.setRawArtifactRef(domain.getRawArtifactRef());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    // --- ReceiptEvidence ---
    public static ReceiptEvidence toDomain(ReceiptEvidenceEntity entity) {
        if (entity == null) return null;
        ReceiptEvidence domain = new ReceiptEvidence();
        domain.setId(entity.getId());
        domain.setExtractionId(entity.getExtractionId());
        domain.setReceiptId(entity.getReceiptId());
        domain.setPageId(entity.getPageId());
        domain.setFieldPath(entity.getFieldPath());
        domain.setBoxYmin(entity.getBoxYmin());
        domain.setBoxXmin(entity.getBoxXmin());
        domain.setBoxYmax(entity.getBoxYmax());
        domain.setBoxXmax(entity.getBoxXmax());
        domain.setExtractedText(entity.getExtractedText());
        domain.setConfidenceScore(entity.getConfidenceScore());
        domain.setCreatedAt(entity.getCreatedAt());
        return domain;
    }

    public static ReceiptEvidenceEntity toEntity(ReceiptEvidence domain) {
        if (domain == null) return null;
        ReceiptEvidenceEntity entity = new ReceiptEvidenceEntity();
        entity.setId(domain.getId());
        entity.setExtractionId(domain.getExtractionId());
        entity.setReceiptId(domain.getReceiptId());
        entity.setPageId(domain.getPageId());
        entity.setFieldPath(domain.getFieldPath());
        entity.setBoxYmin(domain.getBoxYmin());
        entity.setBoxXmin(domain.getBoxXmin());
        entity.setBoxYmax(domain.getBoxYmax());
        entity.setBoxXmax(domain.getBoxXmax());
        entity.setExtractedText(domain.getExtractedText());
        entity.setConfidenceScore(domain.getConfidenceScore());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    // --- ReceiptDraft ---
    public static ReceiptDraft toDomain(ReceiptDraftEntity entity) {
        if (entity == null) return null;
        ReceiptDraft domain = new ReceiptDraft();
        domain.setId(entity.getId());
        domain.setReceiptId(entity.getReceiptId());
        domain.setExtractionId(entity.getExtractionId());
        domain.setVersion(entity.getVersion());
        domain.setMerchantName(entity.getMerchantName());
        domain.setTransactionDate(entity.getTransactionDate());
        domain.setCurrency(entity.getCurrency());
        domain.setTotalAmount(entity.getTotalAmount());
        domain.setAccountId(entity.getAccountId());
        domain.setCategoryId(entity.getCategoryId());
        domain.setNote(entity.getNote());
        domain.setValidationWarnings(entity.getValidationWarnings());
        domain.setStatus(entity.getStatus());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }

    public static ReceiptDraftEntity toEntity(ReceiptDraft domain) {
        if (domain == null) return null;
        ReceiptDraftEntity entity = new ReceiptDraftEntity();
        entity.setId(domain.getId());
        entity.setReceiptId(domain.getReceiptId());
        entity.setExtractionId(domain.getExtractionId());
        entity.setVersion(domain.getVersion());
        entity.setMerchantName(domain.getMerchantName());
        entity.setTransactionDate(domain.getTransactionDate());
        entity.setCurrency(domain.getCurrency());
        entity.setTotalAmount(domain.getTotalAmount());
        entity.setAccountId(domain.getAccountId());
        entity.setCategoryId(domain.getCategoryId());
        entity.setNote(domain.getNote());
        entity.setValidationWarnings(domain.getValidationWarnings());
        entity.setStatus(domain.getStatus());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public static void copyToEntity(ReceiptDraft domain, ReceiptDraftEntity entity) {
        if (domain == null || entity == null) return;
        entity.setExtractionId(domain.getExtractionId());
        entity.setMerchantName(domain.getMerchantName());
        entity.setTransactionDate(domain.getTransactionDate());
        entity.setCurrency(domain.getCurrency());
        entity.setTotalAmount(domain.getTotalAmount());
        entity.setAccountId(domain.getAccountId());
        entity.setCategoryId(domain.getCategoryId());
        entity.setNote(domain.getNote());
        entity.setValidationWarnings(domain.getValidationWarnings());
        entity.setStatus(domain.getStatus());
        if (domain.getUpdatedAt() != null) {
            entity.setUpdatedAt(domain.getUpdatedAt());
        }
    }

    // --- ReceiptDraftItem ---
    public static ReceiptDraftItem toDomain(ReceiptDraftItemEntity entity) {
        if (entity == null) return null;
        ReceiptDraftItem domain = new ReceiptDraftItem();
        domain.setId(entity.getId());
        domain.setDraftId(entity.getDraftId());
        domain.setOrdinal(entity.getOrdinal());
        domain.setLabel(entity.getLabel());
        domain.setQuantity(entity.getQuantity());
        domain.setUnitPrice(entity.getUnitPrice());
        domain.setAmount(entity.getAmount());
        domain.setCreatedAt(entity.getCreatedAt());
        return domain;
    }

    public static ReceiptDraftItemEntity toEntity(ReceiptDraftItem domain) {
        if (domain == null) return null;
        ReceiptDraftItemEntity entity = new ReceiptDraftItemEntity();
        entity.setId(domain.getId());
        entity.setDraftId(domain.getDraftId());
        entity.setOrdinal(domain.getOrdinal());
        entity.setLabel(domain.getLabel());
        entity.setQuantity(domain.getQuantity());
        entity.setUnitPrice(domain.getUnitPrice());
        entity.setAmount(domain.getAmount());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    // --- ReceiptDraftRevision ---
    public static ReceiptDraftRevision toDomain(ReceiptDraftRevisionEntity entity) {
        if (entity == null) return null;
        ReceiptDraftRevision domain = new ReceiptDraftRevision();
        domain.setId(entity.getId());
        domain.setDraftId(entity.getDraftId());
        domain.setVersion(entity.getVersion());
        domain.setActorId(entity.getActorId());
        domain.setPatchData(entity.getPatchData());
        domain.setReason(entity.getReason());
        domain.setCreatedAt(entity.getCreatedAt());
        return domain;
    }

    public static ReceiptDraftRevisionEntity toEntity(ReceiptDraftRevision domain) {
        if (domain == null) return null;
        ReceiptDraftRevisionEntity entity = new ReceiptDraftRevisionEntity();
        entity.setId(domain.getId());
        entity.setDraftId(domain.getDraftId());
        entity.setVersion(domain.getVersion());
        entity.setActorId(domain.getActorId());
        entity.setPatchData(domain.getPatchData());
        entity.setReason(domain.getReason());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    // --- ReceiptPosting ---
    public static ReceiptPosting toDomain(ReceiptPostingEntity entity) {
        if (entity == null) return null;
        return new ReceiptPosting(
                entity.getReceiptId(),
                entity.getTransactionId(),
                entity.getConfirmedVersion(),
                entity.getConfirmedSnapshot());
    }

    public static ReceiptPostingEntity toEntity(ReceiptPosting domain) {
        if (domain == null) return null;
        return new ReceiptPostingEntity(
                domain.getReceiptId(),
                domain.getTransactionId(),
                domain.getConfirmedVersion(),
                domain.getConfirmedSnapshot());
    }

    // --- ReceiptUploadIntent ---
    public static ReceiptUploadIntent toDomain(ReceiptUploadIntentEntity entity) {
        if (entity == null) return null;
        ReceiptUploadIntent domain = new ReceiptUploadIntent();
        domain.setId(entity.getId());
        domain.setReceiptId(entity.getReceiptId());
        domain.setOrdinal(entity.getOrdinal());
        domain.setStagingKey(entity.getStagingKey());
        domain.setExpectedFileName(entity.getExpectedFileName());
        domain.setExpectedMimeType(entity.getExpectedMimeType());
        domain.setExpectedSizeBytes(entity.getExpectedSizeBytes());
        domain.setExpiresAt(entity.getExpiresAt());
        domain.setCompletedAt(entity.getCompletedAt());
        domain.setStatus(entity.getStatus());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }

    public static ReceiptUploadIntentEntity toEntity(ReceiptUploadIntent domain) {
        if (domain == null) return null;
        ReceiptUploadIntentEntity entity = new ReceiptUploadIntentEntity();
        entity.setId(domain.getId());
        entity.setReceiptId(domain.getReceiptId());
        entity.setOrdinal(domain.getOrdinal());
        entity.setStagingKey(domain.getStagingKey());
        entity.setExpectedFileName(domain.getExpectedFileName());
        entity.setExpectedMimeType(domain.getExpectedMimeType());
        entity.setExpectedSizeBytes(domain.getExpectedSizeBytes());
        entity.setExpiresAt(domain.getExpiresAt());
        entity.setCompletedAt(domain.getCompletedAt());
        entity.setStatus(domain.getStatus());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public static void copyToEntity(ReceiptUploadIntent domain, ReceiptUploadIntentEntity entity) {
        if (domain == null || entity == null) return;
        entity.setCompletedAt(domain.getCompletedAt());
        entity.setStatus(domain.getStatus());
        if (domain.getUpdatedAt() != null) {
            entity.setUpdatedAt(domain.getUpdatedAt());
        }
    }

    // --- ReceiptEvent ---
    public static ReceiptEvent toDomain(ReceiptEventEntity entity) {
        if (entity == null) return null;
        ReceiptEvent domain =
                new ReceiptEvent(
                        entity.getId(),
                        entity.getOwnerId(),
                        entity.getSequence(),
                        entity.getReceiptId(),
                        entity.getAggregateVersion(),
                        entity.getEventType(),
                        entity.getPayload());
        domain.setPublishedAt(entity.getPublishedAt());
        domain.setCreatedAt(entity.getCreatedAt());
        return domain;
    }

    public static ReceiptEventEntity toEntity(ReceiptEvent domain) {
        if (domain == null) return null;
        ReceiptEventEntity entity =
                new ReceiptEventEntity(
                        domain.getId(),
                        domain.getOwnerId(),
                        domain.getSequence(),
                        domain.getReceiptId(),
                        domain.getAggregateVersion(),
                        domain.getEventType(),
                        domain.getPayload());
        entity.setPublishedAt(domain.getPublishedAt());
        entity.setCreatedAt(domain.getCreatedAt());
        return entity;
    }

    public static void copyToEntity(ReceiptEvent domain, ReceiptEventEntity entity) {
        if (domain == null || entity == null) return;
        entity.setPublishedAt(domain.getPublishedAt());
    }

    // --- ReceiptEventCursor ---
    public static ReceiptEventCursor toDomain(ReceiptEventCursorEntity entity) {
        if (entity == null) return null;
        ReceiptEventCursor domain =
                new ReceiptEventCursor(entity.getOwnerId(), entity.getLastSequence());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }

    public static ReceiptEventCursorEntity toEntity(ReceiptEventCursor domain) {
        if (domain == null) return null;
        ReceiptEventCursorEntity entity =
                new ReceiptEventCursorEntity(domain.getOwnerId(), domain.getLastSequence());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    // --- ReceiptCommand ---
    public static ReceiptCommand toDomain(ReceiptCommandEntity entity) {
        if (entity == null) return null;
        ReceiptCommand domain = new ReceiptCommand();
        domain.setId(entity.getId());
        domain.setOwnerId(entity.getOwnerId());
        domain.setIdempotencyKey(entity.getIdempotencyKey());
        domain.setCommandType(entity.getCommandType());
        domain.setRequestHash(entity.getRequestHash());
        domain.setStoredResponse(entity.getStoredResponse());
        domain.setStatus(entity.getStatus());
        domain.setCreatedAt(entity.getCreatedAt());
        domain.setUpdatedAt(entity.getUpdatedAt());
        return domain;
    }

    public static ReceiptCommandEntity toEntity(ReceiptCommand domain) {
        if (domain == null) return null;
        ReceiptCommandEntity entity = new ReceiptCommandEntity();
        entity.setId(domain.getId());
        entity.setOwnerId(domain.getOwnerId());
        entity.setIdempotencyKey(domain.getIdempotencyKey());
        entity.setCommandType(domain.getCommandType());
        entity.setRequestHash(domain.getRequestHash());
        entity.setStoredResponse(domain.getStoredResponse());
        entity.setStatus(domain.getStatus());
        entity.setCreatedAt(domain.getCreatedAt());
        entity.setUpdatedAt(domain.getUpdatedAt());
        return entity;
    }

    public static void copyToEntity(ReceiptCommand domain, ReceiptCommandEntity entity) {
        if (domain == null || entity == null) return;
        entity.setStoredResponse(domain.getStoredResponse());
        entity.setStatus(domain.getStatus());
        if (domain.getUpdatedAt() != null) {
            entity.setUpdatedAt(domain.getUpdatedAt());
        }
    }
}
