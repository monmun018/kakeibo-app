package kakeibo.contexts.receipt.application;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.application.port.ReceiptEventOutboxPort;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.domain.Receipt;
import kakeibo.contexts.receipt.domain.ReceiptAsset;
import kakeibo.contexts.receipt.domain.ReceiptAssetRepository;
import kakeibo.contexts.receipt.domain.ReceiptRepository;
import kakeibo.contexts.receipt.domain.ReceiptRun;
import kakeibo.contexts.receipt.domain.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.ReceiptRunState;
import kakeibo.contexts.receipt.domain.ReceiptState;
import kakeibo.contexts.receipt.domain.ReceiptUploadIntent;
import kakeibo.contexts.receipt.domain.ReceiptUploadIntentStatus;
import kakeibo.platform.id.UuidGenerator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates direct-to-storage presigned upload intents, multi-asset staging promotion, and
 * completion gating before transitioning receipts to processing.
 */
@Service
public class ReceiptUploadIntentService {

    public static final long MAX_FILE_SIZE_BYTES = 10 * 1024 * 1024L; // 10 MiB
    public static final Duration INTENT_EXPIRY = Duration.ofMinutes(30);

    public record AssetDeclaration(String fileName, String mimeType, long sizeBytes) {}

    public record UploadIntentItem(
            UUID intentId, int ordinal, String uploadUrl, String stagingKey, OffsetDateTime expiresAt) {}

    public record ReceiptUploadManifest(UUID receiptId, List<UploadIntentItem> intents) {}

    private final ReceiptRepository receiptRepo;
    private final ReceiptUploadIntentRepository intentRepo;
    private final ReceiptAssetRepository assetRepo;
    private final ReceiptRunRepository runRepo;
    private final ReceiptObjectStoragePort storagePort;
    private final ReceiptEventOutboxPort outboxPort;
    private final JdbcTemplate jdbcTemplate;

    public ReceiptUploadIntentService(
            ReceiptRepository receiptRepo,
            ReceiptUploadIntentRepository intentRepo,
            ReceiptAssetRepository assetRepo,
            ReceiptRunRepository runRepo,
            ReceiptObjectStoragePort storagePort,
            ReceiptEventOutboxPort outboxPort,
            JdbcTemplate jdbcTemplate) {
        this.receiptRepo = receiptRepo;
        this.intentRepo = intentRepo;
        this.assetRepo = assetRepo;
        this.runRepo = runRepo;
        this.storagePort = storagePort;
        this.outboxPort = outboxPort;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Registers a new receipt upload manifest and allocates presigned staging upload URLs.
     *
     * @param ownerId user ID owning the receipt
     * @param assets ordered declaration of files to be uploaded
     * @return manifest containing receipt ID and list of upload intent URLs
     */
    @Transactional
    public ReceiptUploadManifest registerReceiptUploadManifest(
            String ownerId, List<AssetDeclaration> assets) {
        // Step 1: Validate file size limits
        for (AssetDeclaration asset : assets) {
            if (asset.sizeBytes() > MAX_FILE_SIZE_BYTES) {
                throw new IllegalArgumentException(
                        "File size exceeds maximum limit of 10 MiB: " + asset.fileName());
            }
        }

        UUID ownerUuid = resolveOwnerUuid(ownerId);
        ensureUserExists(ownerUuid);

        // Step 2: Create root receipt aggregate
        UUID receiptId = UuidGenerator.nextUuid();
        Receipt receipt = new Receipt(receiptId, ownerUuid, ReceiptState.UPLOADING, 0L);
        receipt.setExpectedAssetCount(assets.size());
        receiptRepo.save(receipt);

        // Step 3: Allocate upload intents and presigned URLs
        List<UploadIntentItem> intentItems = new ArrayList<>();
        OffsetDateTime expiresAt = OffsetDateTime.now().plus(INTENT_EXPIRY);

        for (int i = 0; i < assets.size(); i++) {
            int ordinal = i + 1;
            AssetDeclaration item = assets.get(i);
            UUID intentId = UuidGenerator.nextUuid();
            String stagingKey = "staging/" + ownerUuid + "/" + intentId + "/" + item.fileName();

            ReceiptUploadIntent intent = new ReceiptUploadIntent();
            intent.setId(intentId);
            intent.setReceiptId(receiptId);
            intent.setOrdinal(ordinal);
            intent.setStagingKey(stagingKey);
            intent.setExpectedFileName(item.fileName());
            intent.setExpectedMimeType(item.mimeType());
            intent.setExpectedSizeBytes(item.sizeBytes());
            intent.setExpiresAt(expiresAt);
            intent.setStatus(ReceiptUploadIntentStatus.PENDING);
            intent.setCreatedAt(OffsetDateTime.now());
            intent.setUpdatedAt(OffsetDateTime.now());
            intentRepo.save(intent);

            String uploadUrl =
                    storagePort.generatePresignedUploadUrl(
                            stagingKey, item.mimeType(), item.sizeBytes(), INTENT_EXPIRY);
            intentItems.add(new UploadIntentItem(intentId, ordinal, uploadUrl, stagingKey, expiresAt));
        }

        return new ReceiptUploadManifest(receiptId, intentItems);
    }

    /**
     * Stores binary payload directly into staging object storage for a declared upload intent.
     *
     * @param ownerId authenticated user identifier owning the receipt
     * @param receiptId parent receipt identifier
     * @param intentId upload intent identifier
     * @param bytes raw asset binary bytes
     */
    @Transactional
    public void storeStagingAsset(String ownerId, UUID receiptId, UUID intentId, byte[] bytes) {
        // Step 1: Validate payload presence and user ownership
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("Asset binary content cannot be empty");
        }
        UUID ownerUuid = resolveOwnerUuid(ownerId);
        receiptRepo
                .findByIdAndOwnerId(receiptId, ownerUuid)
                .orElseThrow(() -> new IllegalArgumentException("Receipt not found: " + receiptId));

        // Step 2: Resolve upload intent and verify parent linkage
        ReceiptUploadIntent intent =
                intentRepo
                        .findById(intentId)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Upload intent not found: " + intentId));
        if (!intent.getReceiptId().equals(receiptId)) {
            throw new IllegalArgumentException(
                    "Upload intent " + intentId + " does not belong to receipt " + receiptId);
        }

        // Step 3: Write payload to staging object storage
        storagePort.write(intent.getStagingKey(), bytes);
    }

    /**
     * Marks an individual asset upload as completed, verifies/promotes its storage key, and triggers
     * background processing if all expected assets are complete.
     *
     * @param ownerId user ID owning the receipt
     * @param receiptId parent receipt ID
     * @param intentId completed intent ID
     */
    @Transactional
    public void completeAssetUpload(String ownerId, UUID receiptId, UUID intentId) {
        UUID ownerUuid = resolveOwnerUuid(ownerId);

        // Step 1: Acquire pessimistic write lock on parent receipt to serialize concurrent asset
        // completions
        Receipt receipt =
                receiptRepo
                        .findByIdAndOwnerIdForUpdate(receiptId, ownerUuid)
                        .orElseThrow(() -> new IllegalArgumentException("Receipt not found: " + receiptId));

        // Step 2: Idempotent replay check under parent lock before accessing staging
        ReceiptUploadIntent intent =
                intentRepo
                        .findById(intentId)
                        .orElseThrow(
                                () -> new IllegalArgumentException("Upload intent not found: " + intentId));

        if (!intent.getReceiptId().equals(receiptId)) {
            throw new IllegalArgumentException(
                    "Upload intent " + intentId + " does not belong to receipt " + receiptId);
        }

        if (intent.getStatus() == ReceiptUploadIntentStatus.COMPLETED) {
            return; // Idempotent: return without touching staging or re-promoting
        }

        boolean assetAlreadyExists =
                assetRepo.findByReceiptIdOrderByOrdinalAsc(receiptId).stream()
                        .anyMatch(a -> a.getOrdinal() == intent.getOrdinal());
        if (assetAlreadyExists) {
            intent.setStatus(ReceiptUploadIntentStatus.COMPLETED);
            intentRepo.save(intent);
            return;
        }

        // Step 3: Verify and promote staging object to immutable key
        UUID assetId = UuidGenerator.nextUuid();
        String targetKey =
                "receipts/"
                        + ownerUuid
                        + "/"
                        + receiptId
                        + "/"
                        + assetId
                        + "/"
                        + intent.getExpectedFileName();
        String sha256 =
                storagePort.verifyAndPromoteStagingObject(
                        intent.getStagingKey(),
                        targetKey,
                        intent.getExpectedMimeType(),
                        intent.getExpectedSizeBytes());

        ReceiptAsset asset = new ReceiptAsset();
        asset.setId(assetId);
        asset.setReceiptId(receiptId);
        asset.setOrdinal(intent.getOrdinal());
        asset.setObjectKey(targetKey);
        asset.setSha256Hash(sha256 != null ? sha256 : "unverified-hash");
        asset.setMimeType(intent.getExpectedMimeType());
        asset.setSizeBytes(intent.getExpectedSizeBytes());
        asset.setFileName(intent.getExpectedFileName());
        asset.setCreatedAt(OffsetDateTime.now());
        assetRepo.save(asset);

        intent.setStatus(ReceiptUploadIntentStatus.COMPLETED);
        intent.setCompletedAt(OffsetDateTime.now());
        intent.setUpdatedAt(OffsetDateTime.now());
        intentRepo.save(intent);

        // Step 4: Evaluate overall completion under row lock
        if (receipt.getState() != ReceiptState.UPLOADING) {
            return;
        }

        List<ReceiptUploadIntent> allIntents = intentRepo.findByReceiptIdOrderByOrdinalAsc(receiptId);
        long completedCount =
                allIntents.stream()
                        .filter(i -> i.getStatus() == ReceiptUploadIntentStatus.COMPLETED)
                        .count();

        if (completedCount == receipt.getExpectedAssetCount()) {
            UUID runId = UuidGenerator.nextUuid();
            ReceiptRun run = new ReceiptRun();
            run.setId(runId);
            run.setReceiptId(receiptId);
            run.setAttempt(1);
            run.setState(ReceiptRunState.QUEUED);
            run.setStage(ReceiptRunStage.QUEUED);
            run.setStartedAt(OffsetDateTime.now());
            run.setCreatedAt(OffsetDateTime.now());
            run.setUpdatedAt(OffsetDateTime.now());
            runRepo.save(run);

            receipt.setState(ReceiptState.PROCESSING);
            receipt.setActiveRunId(runId);
            receipt.setUpdatedAt(OffsetDateTime.now());
            receiptRepo.save(receipt);

            // Step 5: Enqueue background processing job via transactional outbox
            // Ensures worker cannot consume job before database transaction commits
            String primaryObjectKey =
                    assetRepo.findByReceiptIdOrderByOrdinalAsc(receiptId).stream()
                            .filter(a -> a.getOrdinal() == 1)
                            .findFirst()
                            .map(ReceiptAsset::getObjectKey)
                            .orElse(targetKey);

            outboxPort.appendJobQueued(
                    new ReceiptEventOutboxPort.JobQueuedEvent(
                            runId, receiptId, ownerUuid, primaryObjectKey, 1, OffsetDateTime.now()));
        }
    }

    private UUID resolveOwnerUuid(String ownerId) {
        try {
            return UUID.fromString(ownerId);
        } catch (IllegalArgumentException e) {
            return UUID.nameUUIDFromBytes(ownerId.getBytes(StandardCharsets.UTF_8));
        }
    }

    private void ensureUserExists(UUID ownerUuid) {
        jdbcTemplate.update(
                """
                        INSERT INTO users (id, email, password_hash, role, base_currency)
                        VALUES (?, ?, 'pass', 'USER', 'VND')
                        ON CONFLICT (id) DO NOTHING
                        """,
                ownerUuid,
                "user-" + ownerUuid + "@auto.kakeibo");
    }
}
