package kakeibo.contexts.receipt.application.port;

import java.util.List;

/** Supplies receipt-processing policy values without exposing the configuration mechanism. */
public interface ReceiptConfigurationPort {
    /** Returns the maximum accepted upload size in bytes. */
    long maxFileSizeBytes();

    /** Returns the normalized media types accepted by the receipt workflow. */
    List<String> allowedContentTypes();

    /** Returns how long a registered upload may remain incomplete. */
    int awaitingUploadTtlMinutes();

    /** Returns the lifetime used when issuing receipt preview access. */
    int previewUrlTtlMinutes();

    /** Returns how long a queued job may wait before being failed as timed out. */
    int queuedTimeoutMinutes();

    /** Returns how long an active processing job may run without completion. */
    int processingTimeoutMinutes();

    /** Returns the active processing mode (e.g. jp-local or legacy). */
    default String processingMode() {
        return "legacy";
    }

    /** Returns the active receipt profile (e.g. jp-receipt-v1). */
    default String profile() {
        return "legacy";
    }
}
