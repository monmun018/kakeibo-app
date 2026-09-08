package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import kakeibo.contexts.receipt.application.ReceiptRepository;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService.AssetDeclaration;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService.ReceiptUploadManifest;
import kakeibo.contexts.receipt.domain.model.Receipt;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptObjectStorage;
import kakeibo.contexts.receipt.infrastructure.ocr.ReceiptOcrProperties;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptAssetRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptRunRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.JpaReceiptUploadIntentRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.amqp.autoconfigure.RabbitAutoConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

@SpringBootTest(classes = ReceiptUploadIntentTest.TestConfig.class)
class ReceiptUploadIntentTest {

  @SpringBootConfiguration
  @EnableAutoConfiguration(exclude = {RabbitAutoConfiguration.class})
  @Import({
    ReceiptUploadIntentService.class,
    ReceiptObjectStorage.class,
    ReceiptOcrProperties.class,
    JpaReceiptRepository.class,
    JpaReceiptUploadIntentRepository.class,
    JpaReceiptAssetRepository.class,
    JpaReceiptRunRepository.class
  })
  static class TestConfig {}

  @Autowired private ReceiptUploadIntentService intentService;

  @Autowired private ReceiptRepository receiptRepo;

  @Test
  @DisplayName("Rejects intent exceeding maximum file size (10 MiB)")
  void rejectsIntentExceedingMaximumFileSize() {
    long twelveMegabytes = 12 * 1024 * 1024L;
    List<AssetDeclaration> items =
        List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", twelveMegabytes));
    assertThatThrownBy(() -> intentService.registerReceiptUploadManifest("owner-1", items))
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("File size exceeds maximum limit of 10 MiB");
  }

  @Test
  @DisplayName("Transitions to PROCESSING only when all assets are completed")
  void multiAssetOnlyTransitionsToProcessingWhenAllAssetsAreCompleted() {
    String ownerId = "owner-" + UUID.randomUUID();
    List<AssetDeclaration> items =
        List.of(
            new AssetDeclaration("front.jpg", "image/jpeg", 1024L),
            new AssetDeclaration("back.jpg", "image/jpeg", 2048L));
    ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
    UUID receiptId = manifest.receiptId();

    // Complete asset 2 first (out of order completion)
    UUID intent2 = manifest.intents().get(1).intentId();
    intentService.completeAssetUpload(ownerId, receiptId, intent2);

    Receipt afterOne = receiptRepo.findById(receiptId).orElseThrow();
    assertThat(afterOne.getState()).isEqualTo(ReceiptState.UPLOADING);
    assertThat(afterOne.getActiveRunId()).isNull();

    // Complete asset 1
    UUID intent1 = manifest.intents().get(0).intentId();
    intentService.completeAssetUpload(ownerId, receiptId, intent1);

    Receipt afterBoth = receiptRepo.findById(receiptId).orElseThrow();
    assertThat(afterBoth.getState()).isEqualTo(ReceiptState.PROCESSING);
    assertThat(afterBoth.getActiveRunId()).isNotNull();
  }

  @Test
  @DisplayName("Concurrent asset completions do not race and get stuck in UPLOADING")
  void concurrentAssetCompletionsDoNotGetStuckInUploading() throws Exception {
    String ownerId = "owner-" + UUID.randomUUID();
    List<AssetDeclaration> items =
        List.of(
            new AssetDeclaration("page1.jpg", "image/jpeg", 1024L),
            new AssetDeclaration("page2.jpg", "image/jpeg", 2048L));
    ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
    UUID receiptId = manifest.receiptId();
    UUID intent1 = manifest.intents().get(0).intentId();
    UUID intent2 = manifest.intents().get(1).intentId();

    ExecutorService pool = Executors.newFixedThreadPool(2);
    CountDownLatch startLatch = new CountDownLatch(1);

    Future<?> f1 =
        pool.submit(
            () -> {
              startLatch.await();
              intentService.completeAssetUpload(ownerId, receiptId, intent1);
              return null;
            });
    Future<?> f2 =
        pool.submit(
            () -> {
              startLatch.await();
              intentService.completeAssetUpload(ownerId, receiptId, intent2);
              return null;
            });

    startLatch.countDown();
    f1.get(10, TimeUnit.SECONDS);
    f2.get(10, TimeUnit.SECONDS);
    pool.shutdown();

    Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
    assertThat(receipt.getState()).isEqualTo(ReceiptState.PROCESSING);
    assertThat(receipt.getActiveRunId()).isNotNull();
  }

  @Test
  @DisplayName("Missing asset does not transition to PROCESSING")
  void missingAssetDoesNotEnqueueProcessingRun() {
    String ownerId = "owner-" + UUID.randomUUID();
    List<AssetDeclaration> items =
        List.of(
            new AssetDeclaration("page1.jpg", "image/jpeg", 1024L),
            new AssetDeclaration("page2.jpg", "image/jpeg", 1024L));
    ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
    UUID receiptId = manifest.receiptId();

    // Complete only page 1, never complete page 2
    intentService.completeAssetUpload(ownerId, receiptId, manifest.intents().get(0).intentId());

    Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
    assertThat(receipt.getState()).isEqualTo(ReceiptState.UPLOADING);
    assertThat(receipt.getActiveRunId()).isNull();
  }
}
