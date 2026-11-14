package kakeibo.contexts.receipt.application;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import kakeibo.contexts.receipt.application.port.ReceiptOcrPort.OcrAuditMetadata;
import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort.ParserAuditMetadata;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptProcessingJob;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import org.springframework.stereotype.Component;
import tools.jackson.core.type.TypeReference;

/** Captures and compares editable receipt draft values for durable correction auditing. */
@Component
public final class ReceiptAuditTrail {

    private final ReceiptJsonCodec jsonCodec;

    /** Creates the audit capability with durable JSON decoding support. */
    public ReceiptAuditTrail(ReceiptJsonCodec jsonCodec) {
        this.jsonCodec = jsonCodec;
    }

    /** Returns field replacements between two draft states in stable boundary order. */
    public List<Change> diff(ReceiptDraft before, ReceiptDraft after) {
        return diff(snapshot(before), after);
    }

    /** Captures editable draft values before a mutation is applied. */
    public Snapshot snapshot(ReceiptDraft draft) {
        return new Snapshot(
                draft.getMerchantName(),
                draft.getPurchasedAt(),
                draft.getCurrency(),
                draft.getSubtotal(),
                draft.getTax(),
                draft.getTotal(),
                draft.getCategoryId(),
                readItems(draft));
    }

    /** Returns field replacements from a captured state to the current draft. */
    public List<Change> diff(Snapshot before, ReceiptDraft after) {
        List<Change> changes = new ArrayList<>();
        addChange(changes, "merchantName", before.merchantName(), after.getMerchantName());
        addChange(changes, "purchasedAt", before.purchasedAt(), after.getPurchasedAt());
        addChange(changes, "currency", before.currency(), after.getCurrency());
        addChange(changes, "subtotal", before.subtotal(), after.getSubtotal());
        addChange(changes, "tax", before.tax(), after.getTax());
        addChange(changes, "total", before.total(), after.getTotal());
        addChange(changes, "categoryId", before.categoryId(), after.getCategoryId());
        addChange(changes, "items", before.items(), readItems(after));
        return changes;
    }

    /** Captures bounded provider attribution before processing begins. */
    public ProcessingSnapshot capture(
            OcrAuditMetadata ocrMetadata, ParserAuditMetadata parserMetadata) {
        return new ProcessingSnapshot(
                trimToNull(ocrMetadata.provider(), 80),
                trimToNull(ocrMetadata.engine(), 120),
                trimToNull(parserMetadata.provider(), 80),
                trimToNull(parserMetadata.modelName(), 120),
                trimToNull(parserMetadata.promptVersion(), 40));
    }

    /** Applies one immutable processing attribution to its session and job. */
    public void apply(ReceiptSession session, ReceiptProcessingJob job, ProcessingSnapshot snapshot) {
        session.setOcrProvider(snapshot.ocrProvider());
        session.setOcrEngine(snapshot.ocrEngine());
        session.setParserProvider(snapshot.parserProvider());
        session.setParserModel(snapshot.parserModel());
        session.setParserPromptVersion(snapshot.parserPromptVersion());
        job.setOcrProvider(snapshot.ocrProvider());
        job.setOcrEngine(snapshot.ocrEngine());
        job.setParserProvider(snapshot.parserProvider());
        job.setParserModel(snapshot.parserModel());
        job.setParserPromptVersion(snapshot.parserPromptVersion());
    }

    /** Applies the processing attribution that produced a persisted draft. */
    public void apply(ReceiptDraft draft, ProcessingSnapshot snapshot) {
        draft.setOcrProvider(snapshot.ocrProvider());
        draft.setOcrEngine(snapshot.ocrEngine());
        draft.setParserProvider(snapshot.parserProvider());
        draft.setParserModel(snapshot.parserModel());
        draft.setParserPromptVersion(snapshot.parserPromptVersion());
    }

    private List<Object> readItems(ReceiptDraft draft) {
        return jsonCodec.read(draft.getItemsJson(), new TypeReference<List<Object>>() {}, List.of());
    }

    private void addChange(List<Change> changes, String field, Object before, Object after) {
        if (!Objects.equals(before, after)) {
            changes.add(new Change(field, "replace", before, after));
        }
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

    /** One field-level audit replacement. */
    public record Change(String field, String changeType, Object before, Object after) {}

    /** Immutable provider attribution shared by a processing attempt and its draft. */
    public record ProcessingSnapshot(
            String ocrProvider,
            String ocrEngine,
            String parserProvider,
            String parserModel,
            String parserPromptVersion) {}

    /** Immutable editable draft state captured before mutation. */
    public record Snapshot(
            String merchantName,
            java.time.LocalDate purchasedAt,
            String currency,
            java.math.BigDecimal subtotal,
            java.math.BigDecimal tax,
            java.math.BigDecimal total,
            UUID categoryId,
            List<Object> items) {}
}
