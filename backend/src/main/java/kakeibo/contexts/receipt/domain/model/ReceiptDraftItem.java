package kakeibo.contexts.receipt.domain.model;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Line item within a receipt review draft. */
@Getter
@Setter
@NoArgsConstructor
public class ReceiptDraftItem {

    private UUID id;
    private UUID draftId;
    private Integer ordinal;
    private String label;
    private BigDecimal quantity = BigDecimal.ONE;
    private BigDecimal unitPrice;
    private BigDecimal amount;
    private OffsetDateTime createdAt;
}
