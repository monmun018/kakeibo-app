package kakeibo.contexts.receipt.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class ReceiptAuditTrailTest {

    private final ReceiptAuditTrail auditTrail =
            new ReceiptAuditTrail(new ReceiptJsonCodec(new ObjectMapper()));

    @Test
    void reportsChangedDraftFieldsInBoundaryOrder() {
        ReceiptDraft before = draft("Old Store", "1000");
        ReceiptDraft after = draft("New Store", "1200");

        assertThat(auditTrail.diff(before, after))
                .extracting(ReceiptAuditTrail.Change::field)
                .containsExactly("merchantName", "total");
    }

    @Test
    void reportsNoChangesForEquivalentDraftValues() {
        ReceiptDraft before = draft("Store", "1000.00");
        ReceiptDraft after = draft("Store", "1000.00");

        assertThat(auditTrail.diff(before, after)).isEmpty();
    }

    private ReceiptDraft draft(String merchantName, String total) {
        ReceiptDraft draft = new ReceiptDraft();
        draft.setMerchantName(merchantName);
        draft.setPurchasedAt(LocalDate.of(2026, 8, 12));
        draft.setCurrency("JPY");
        draft.setSubtotal(new BigDecimal("1000"));
        draft.setTax(BigDecimal.ZERO);
        draft.setTotal(new BigDecimal(total));
        draft.setCategoryId(UUID.fromString("00000000-0000-7000-8000-000000000020"));
        draft.setItemsJson("[]");
        return draft;
    }
}
