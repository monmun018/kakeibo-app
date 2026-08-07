package kakeibo.contexts.receipt.application.port;

import java.util.List;

public interface ReceiptConfigurationPort {
  long maxFileSizeBytes();

  List<String> allowedContentTypes();

  int awaitingUploadTtlMinutes();

  int previewUrlTtlMinutes();

  int queuedTimeoutMinutes();

  int processingTimeoutMinutes();
}
