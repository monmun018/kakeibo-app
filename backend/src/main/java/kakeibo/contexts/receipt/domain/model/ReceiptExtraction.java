package kakeibo.contexts.receipt.domain.model;

import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Immutable machine understanding output produced by OCR / VLM engine pipelines. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptExtraction {

    private UUID id;
    private UUID runId;
    private UUID receiptId;
    private String schemaVersion = "1.0";
    private String engineName;
    private String structuredData = "{}";
    private String rawText;
    private String rawArtifactRef;
    private OffsetDateTime createdAt;
}
