package kakeibo.contexts.receipt.application;

import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_EMPTY_FILE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_FILE_METADATA_MISMATCH;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_INVALID_FILE_TYPE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_INVALID_RECEIPT_STATE;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_RETRY_NOT_ALLOWED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.ERROR_UPLOAD_SESSION_EXPIRED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.JOB_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STAGE_QUEUED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_AWAITING_UPLOAD;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_FAILED;
import static kakeibo.contexts.receipt.domain.ReceiptOcrStates.STATUS_PROCESSING;

import java.io.ByteArrayInputStream;
import java.net.URLConnection;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.identity.user.application.IdentityUserDirectory;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort.JobQueuedEvent;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.application.port.ReceiptProcessingPolicy;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptAsset;
import kakeibo.contexts.receipt.domain.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.ReceiptEvent;
import kakeibo.contexts.receipt.domain.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptSession;
import kakeibo.contexts.receipt.domain.ReceiptSessionRepository;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.platform.id.UuidGenerator;
import kakeibo.sharedkernel.application.ConflictException;
import kakeibo.sharedkernel.application.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owns receipt upload registration, binary storage, retry scheduling across both the redesigned
 * Receipt aggregate and legacy ReceiptSession workflow, and unconfirmed receipt cancellation.
 */
@Service
@RequiredArgsConstructor
public class ReceiptUploadCommandService {

    private static final Logger log = LoggerFactory.getLogger(ReceiptUploadCommandService.class);
    private static final int MAX_FILENAME_LENGTH = 200;
    private static final int PRIMARY_ASSET_ORDINAL = 1;
    private static final int INITIAL_STAGE_ATTEMPT = 1;
    private static final long DEFAULT_RECEIPT_VERSION = 1L;
    private static final int PDF_SIGNATURE_LENGTH = 4;
    private static final int PNG_SIGNATURE_LENGTH = 4;
    private static final int JPEG_SIGNATURE_LENGTH = 3;
    private static final int UNSIGNED_BYTE_MASK = 0xFF;
    private static final int PDF_MAGIC_0 = 0x25;
    private static final int PDF_MAGIC_1 = 0x50;
    private static final int PDF_MAGIC_2 = 0x44;
    private static final int PDF_MAGIC_3 = 0x46;
    private static final int PNG_MAGIC_0 = 0x89;
    private static final int PNG_MAGIC_1 = 0x50;
    private static final int PNG_MAGIC_2 = 0x4E;
    private static final int PNG_MAGIC_3 = 0x47;
    private static final int JPEG_MAGIC_0 = 0xFF;
    private static final int JPEG_MAGIC_1 = 0xD8;
    private static final int JPEG_MAGIC_2 = 0xFF;

    private final ReceiptRepository receiptRepo;
    private final ReceiptAssetRepository assetRepo;
    private final ReceiptRunLeaseManager leaseManager;
    private final ReceiptEventOutboxPort eventOutbox;
    private final ReceiptUserEventCursorService cursorService;
    private final ReceiptEventRepository receiptEventRepo;
    private final ReceiptSessionRepository receiptSessions;
    private final ReceiptJobRepository receiptJobs;
    private final IdentityUserDirectory identityUsers;
    private final ReceiptObjectStoragePort objectStorage;
    private final ReceiptProcessingPolicy configuration;

    /** Registers upload intent and returns a short-lived binary upload instruction. */
    @Transactional
    public RegisterUploadResult registerUpload(RegisterUploadCommand command) {
        // Step 1: Validate declared file metadata and verify owner exists
        validateDeclaredFile(command.contentType(), command.sizeBytes());
        identityUsers
                .findUserById(command.userId())
                .orElseThrow(() -> new NotFoundException("User not found"));

        // Step 2: Persist awaiting-upload session with configured TTL
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        ReceiptSession session = new ReceiptSession();
        session.setUserId(command.userId());
        session.setReceiptStatus(STATUS_AWAITING_UPLOAD);
        session.setOriginalFileName(trimToNull(command.fileName(), MAX_FILENAME_LENGTH));
        session.setOriginalContentType(normalizeContentType(command.contentType()));
        session.setOriginalSizeBytes(command.sizeBytes());
        session.setRetryable(false);
        session.setRegistrationAt(now);
        session.setAwaitingUploadExpiresAt(now.plusMinutes(configuration.awaitingUploadTtlMinutes()));
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        session = receiptSessions.save(session);

        // Step 3: Return upload instruction
        return new RegisterUploadResult(
                session.getId(),
                session.getReceiptStatus(),
                new UploadInstructionResult(
                        "POST", "/receipts/" + session.getId() + "/binary", "multipart/form-data"),
                session.getAwaitingUploadExpiresAt());
    }

    /** Stores a registered binary and atomically schedules its first durable processing attempt. */
    @Transactional
    public UploadBinaryResult uploadBinary(UploadBinaryCommand command) {
        // Step 1: Lock owned session and verify awaiting-upload state and expiration
        ReceiptSession session =
                receiptSessions
                        .findOwnedForUpdate(command.receiptId(), command.userId())
                        .orElseThrow(() -> new NotFoundException("Receipt not found"));
        if (!STATUS_AWAITING_UPLOAD.equals(session.getReceiptStatus())) {
            throw new ConflictException(ERROR_INVALID_RECEIPT_STATE);
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        if (session.getAwaitingUploadExpiresAt() != null
                && !now.isBefore(session.getAwaitingUploadExpiresAt())) {
            throw new ConflictException(ERROR_UPLOAD_SESSION_EXPIRED);
        }

        // Step 2: Validate binary payload and verify metadata matches registration
        byte[] bytes = command.bytes();
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException(ERROR_EMPTY_FILE);
        }
        validateDeclaredFile(command.contentType(), bytes.length);
        String actualContentType = sniffContentType(bytes, command.fileName(), command.contentType());
        if (!normalizeFileName(command.fileName())
                        .equals(normalizeFileName(session.getOriginalFileName()))
                || !normalizeContentType(actualContentType)
                        .equals(normalizeContentType(session.getOriginalContentType()))
                || bytes.length != session.getOriginalSizeBytes()) {
            throw new ConflictException(ERROR_FILE_METADATA_MISMATCH);
        }

        // Step 3: Store binary in object storage, queue initial processing job, and append outbox event
        String objectKey =
                objectStorage.buildOriginalObjectKey(
                        session.getUserId(), session.getId(), session.getOriginalFileName());
        objectStorage.write(objectKey, bytes);
        session.setObjectKey(objectKey);
        prepareForQueuedProcessing(session, now);
        ReceiptProcessingJob job =
                receiptJobs.save(newQueuedJob(session, nextAttempt(session.getId()), now));
        receiptSessions.save(session);
        appendQueuedEvent(job, session, now);
        return new UploadBinaryResult(
                session.getId(),
                session.getReceiptStatus(),
                session.getProcessingStage(),
                session.getUploadedAt());
    }

    /** Schedules a new attempt only when the receipt and prior jobs permit retry. */
    @Transactional
    public RetryReceiptResult retryReceipt(RetryReceiptCommand command) {
        // Step 1: Query redesigned Receipt aggregate first
        Optional<Receipt> receiptOpt = receiptRepo.findById(command.receiptId());
        if (receiptOpt.isPresent()) {
            Receipt receipt = receiptOpt.get();
            if (!receipt.getOwnerId().equals(command.userId())) {
                throw new NotFoundException("Receipt not found");
            }
            if (receipt.getState() != ReceiptState.FAILED) {
                throw new ConflictException(ERROR_RETRY_NOT_ALLOWED);
            }

            ReceiptRun savedRun = leaseManager.supersedeWithRetryAttempt(receipt.getId());
            String primaryObjectKey =
                    assetRepo.findByReceiptIdOrderByOrdinalAsc(receipt.getId()).stream()
                            .filter(a -> a.getOrdinal() == PRIMARY_ASSET_ORDINAL)
                            .findFirst()
                            .map(ReceiptAsset::getObjectKey)
                            .orElse(null);

            eventOutbox.appendJobQueued(
                    new JobQueuedEvent(
                            savedRun.getId(),
                            receipt.getId(),
                            receipt.getOwnerId(),
                            primaryObjectKey,
                            savedRun.getAttempt(),
                            OffsetDateTime.now()));

            return new RetryReceiptResult(
                    receipt.getId(),
                    STATUS_PROCESSING,
                    STAGE_QUEUED,
                    savedRun.getId(),
                    savedRun.getAttempt());
        }

        // Step 2: Fall back to legacy session aggregate if present
        ReceiptSession session = null;
        try {
            session =
                    receiptSessions.findOwnedForUpdate(command.receiptId(), command.userId()).orElse(null);
        } catch (Exception ex) {
            log.debug("Legacy receipt_sessions table not available: {}", ex.getMessage());
        }
        if (session == null) {
            throw new NotFoundException("Receipt not found");
        }

        List<ReceiptProcessingJob> activeJobs = receiptJobs.findActive(session.getId());
        if (!activeJobs.isEmpty()) {
            ReceiptProcessingJob active = activeJobs.get(0);
            return new RetryReceiptResult(
                    session.getId(), STATUS_PROCESSING, STAGE_QUEUED, active.getId(), active.getAttemptNo());
        }
        if (!STATUS_FAILED.equals(session.getReceiptStatus())
                || !session.isRetryable()
                || session.getObjectKey() == null) {
            throw new ConflictException(ERROR_RETRY_NOT_ALLOWED);
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        prepareForQueuedProcessing(session, now);
        session.setCompletedAt(null);
        ReceiptProcessingJob job =
                receiptJobs.save(newQueuedJob(session, nextAttempt(session.getId()), now));
        receiptSessions.save(session);
        appendQueuedEvent(job, session, now);
        return new RetryReceiptResult(
                session.getId(),
                session.getReceiptStatus(),
                session.getProcessingStage(),
                job.getId(),
                job.getAttemptNo());
    }

    /**
     * Cancels a receipt that is not yet posted.
     *
     * @param receiptId unique receipt identifier
     * @param ownerId owner UUID
     * @return cancelled receipt entity
     */
    @Transactional
    public Receipt cancelReceipt(UUID receiptId, UUID ownerId) {
        // Step 1: Load and verify owned unconfirmed receipt
        Receipt receipt =
                receiptRepo
                        .findById(receiptId)
                        .orElseThrow(() -> new NotFoundException("Receipt not found: " + receiptId));
        if (!receipt.getOwnerId().equals(ownerId)) {
            throw new NotFoundException("Receipt not found: " + receiptId);
        }
        if (receipt.getState() == ReceiptState.POSTED) {
            throw new ReceiptConflictException("Cannot cancel a receipt that is already posted");
        }

        // Step 2: Transition state to CANCELLED and persist
        receipt.setState(ReceiptState.CANCELLED);
        receipt.setUpdatedAt(OffsetDateTime.now());
        Receipt saved = receiptRepo.save(receipt);

        // Step 3: Append monotonic receipt.cancelled event
        long sequence = cursorService.allocateNextSequence(ownerId);
        String payload =
                String.format(
                        "{\"receiptId\":\"%s\",\"state\":\"CANCELLED\",\"sequence\":%d}", receiptId, sequence);
        ReceiptEvent event =
                new ReceiptEvent(
                        UuidGenerator.nextUuid(),
                        ownerId,
                        sequence,
                        receiptId,
                        receipt.getVersion() != null ? receipt.getVersion() : DEFAULT_RECEIPT_VERSION,
                        "receipt.cancelled",
                        payload);
        receiptEventRepo.save(event);

        return saved;
    }

    /**
     * Transitions an uploaded receipt into the initial processing state while clearing any stale
     * failure details left by an earlier attempt.
     */
    private void prepareForQueuedProcessing(ReceiptSession session, OffsetDateTime now) {
        session.setReceiptStatus(STATUS_PROCESSING);
        session.setProcessingStage(STAGE_QUEUED);
        if (session.getUploadedAt() == null) {
            session.setUploadedAt(now);
        }
        session.setErrorCode(null);
        session.setErrorMessage(null);
        session.setRetryable(false);
        session.setLastStageUpdatedAt(now);
        session.setUpdatedAt(now);
    }

    /** Creates the persisted job state for a specific processing attempt. */
    private ReceiptProcessingJob newQueuedJob(
            ReceiptSession session, int attemptNo, OffsetDateTime now) {
        ReceiptProcessingJob job = new ReceiptProcessingJob();
        job.setReceipt(session);
        job.setJobStatus(JOB_QUEUED);
        job.setStage(STAGE_QUEUED);
        job.setAttemptNo(attemptNo);
        job.setStageAttempt(INITIAL_STAGE_ATTEMPT);
        job.setRetryable(false);
        job.setQueuedAt(now);
        job.setLastHeartbeatAt(now);
        job.setCreatedAt(now);
        job.setUpdatedAt(now);
        return job;
    }

    /** Allocates the next monotonically increasing attempt number for a receipt. */
    private int nextAttempt(UUID receiptId) {
        return receiptJobs.findMaxAttemptNo(receiptId) + 1;
    }

    /** Publishes the durable outbox signal only after the session and job have been prepared. */
    private void appendQueuedEvent(
            ReceiptProcessingJob job, ReceiptSession session, OffsetDateTime now) {
        eventOutbox.appendJobQueued(
                new JobQueuedEvent(
                        job.getId(),
                        session.getId(),
                        session.getUserId(),
                        session.getObjectKey(),
                        job.getAttemptNo(),
                        now));
    }

    /**
     * Rejects empty, oversized, or disallowed uploads before an object-storage write is attempted.
     */
    private void validateDeclaredFile(String contentType, long sizeBytes) {
        if (sizeBytes <= 0) {
            throw new IllegalArgumentException(ERROR_EMPTY_FILE);
        }
        if (sizeBytes > configuration.maxFileSizeBytes()) {
            throw new IllegalArgumentException("FILE_TOO_LARGE");
        }
        String normalized = normalizeContentType(contentType);
        boolean allowed =
                configuration.allowedContentTypes().stream()
                        .map(this::normalizeContentType)
                        .anyMatch(normalized::equals);
        if (!allowed) {
            throw new IllegalArgumentException(ERROR_INVALID_FILE_TYPE);
        }
    }

    /**
     * Resolves the effective media type from content signatures, using the declared type only as a
     * final fallback.
     */
    private String sniffContentType(byte[] bytes, String fileName, String fallback) {
        try {
            String guessed = URLConnection.guessContentTypeFromStream(new ByteArrayInputStream(bytes));
            if (guessed != null) {
                return guessed;
            }
        } catch (Exception ignored) {
            // Signature detection below remains authoritative for supported receipt formats.
        }
        int firstByteIndex = 0;
        int secondByteIndex = 1;
        int thirdByteIndex = 2;
        int fourthByteIndex = 3;
        if (bytes.length >= PDF_SIGNATURE_LENGTH
                && bytes[firstByteIndex] == PDF_MAGIC_0
                && bytes[secondByteIndex] == PDF_MAGIC_1
                && bytes[thirdByteIndex] == PDF_MAGIC_2
                && bytes[fourthByteIndex] == PDF_MAGIC_3) {
            return "application/pdf";
        }
        if (bytes.length >= PNG_SIGNATURE_LENGTH
                && (bytes[firstByteIndex] & UNSIGNED_BYTE_MASK) == PNG_MAGIC_0
                && bytes[secondByteIndex] == PNG_MAGIC_1
                && bytes[thirdByteIndex] == PNG_MAGIC_2
                && bytes[fourthByteIndex] == PNG_MAGIC_3) {
            return "image/png";
        }
        if (bytes.length >= JPEG_SIGNATURE_LENGTH
                && (bytes[firstByteIndex] & UNSIGNED_BYTE_MASK) == JPEG_MAGIC_0
                && (bytes[secondByteIndex] & UNSIGNED_BYTE_MASK) == JPEG_MAGIC_1
                && (bytes[thirdByteIndex] & UNSIGNED_BYTE_MASK) == JPEG_MAGIC_2) {
            return "image/jpeg";
        }
        if (fileName != null && fileName.toLowerCase(Locale.ROOT).endsWith(".pdf")) {
            return "application/pdf";
        }
        return fallback == null ? "" : fallback;
    }

    private String normalizeContentType(String contentType) {
        return contentType == null ? "" : contentType.trim().toLowerCase(Locale.ROOT);
    }

    private String normalizeFileName(String fileName) {
        return fileName == null ? "" : fileName.trim();
    }

    private String trimToNull(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > maxLength ? trimmed.substring(0, maxLength) : trimmed;
    }

    /** Declares metadata for an upload session before binary transfer begins. */
    public record RegisterUploadCommand(
            UUID userId, String fileName, String contentType, long sizeBytes) {}

    /** Returns the registered receipt identity and upload instruction. */
    public record RegisterUploadResult(
            UUID receiptId,
            String receiptStatus,
            UploadInstructionResult upload,
            OffsetDateTime expiresAt) {}

    /** Transport-neutral instruction describing the binary upload endpoint. */
    public record UploadInstructionResult(String method, String url, String contentType) {}

    /** Carries binary content for a previously registered receipt. */
    public record UploadBinaryCommand(
            UUID userId, UUID receiptId, String fileName, String contentType, byte[] bytes) {}

    /** Reports Receipt state after scheduling the first processing attempt. */
    public record UploadBinaryResult(
            UUID receiptId, String receiptStatus, String processingStage, OffsetDateTime uploadedAt) {}

    /** Identifies an owned failed receipt for retry scheduling. */
    public record RetryReceiptCommand(UUID userId, UUID receiptId) {}

    /** Reports the allocated processing attempt after retry scheduling. */
    public record RetryReceiptResult(
            UUID receiptId, String receiptStatus, String processingStage, UUID jobId, int attemptNo) {}
}
