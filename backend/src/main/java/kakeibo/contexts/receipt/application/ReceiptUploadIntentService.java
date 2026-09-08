package kakeibo.contexts.receipt.application;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import kakeibo.contexts.receipt.application.port.ReceiptObjectStoragePort;
import kakeibo.contexts.receipt.domain.model.Receipt;
import kakeibo.contexts.receipt.domain.model.ReceiptAsset;
import kakeibo.contexts.receipt.domain.model.ReceiptRun;
import kakeibo.contexts.receipt.domain.model.ReceiptRunStage;
import kakeibo.contexts.receipt.domain.model.ReceiptRunState;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import kakeibo.contexts.receipt.domain.model.ReceiptUploadIntent;
import kakeibo.contexts.receipt.domain.model.ReceiptUploadIntentStatus;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptAssetJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptRunJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptUploadIntentJpaRepository;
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

  private final ReceiptJpaRepository receiptRepo;
  private final ReceiptUploadIntentJpaRepository intentRepo;
  private final ReceiptAssetJpaRepository assetRepo;
  private final ReceiptRunJpaRepository runRepo;
  private final ReceiptObjectStoragePort storagePort;
  private final JdbcTemplate jdbcTemplate;

  public ReceiptUploadIntentService(
      ReceiptJpaRepository receiptRepo,
      ReceiptUploadIntentJpaRepository intentRepo,
      ReceiptAssetJpaRepository assetRepo,
      ReceiptRunJpaRepository runRepo,
      ReceiptObjectStoragePort storagePort,
      JdbcTemplate jdbcTemplate) {
    this.receiptRepo = receiptRepo;
    this.intentRepo = intentRepo;
    this.assetRepo = assetRepo;
    this.runRepo = runRepo;
    this.storagePort = storagePort;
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
    UUID receiptId = UUID.randomUUID();
    Receipt receipt = new Receipt(receiptId, ownerUuid, ReceiptState.UPLOADING, 0L);
    receipt.setExpectedAssetCount(assets.size());
    receiptRepo.save(receipt);

    // Step 3: Allocate upload intents and presigned URLs
    List<UploadIntentItem> intentItems = new ArrayList<>();
    OffsetDateTime expiresAt = OffsetDateTime.now().plus(INTENT_EXPIRY);

    for (int i = 0; i < assets.size(); i++) {
      int ordinal = i + 1;
      AssetDeclaration item = assets.get(i);
      UUID intentId = UUID.randomUUID();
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

    // Step 2: Find and validate intent
    ReceiptUploadIntent intent =
        intentRepo
            .findById(intentId)
            .orElseThrow(
                () -> new IllegalArgumentException("Upload intent not found: " + intentId));

    if (intent.getStatus() == ReceiptUploadIntentStatus.COMPLETED) {
      return; // Idempotent
    }

    // Step 3: Verify and promote staging object to immutable key
    UUID assetId = UUID.randomUUID();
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
      UUID runId = UUID.randomUUID();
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
