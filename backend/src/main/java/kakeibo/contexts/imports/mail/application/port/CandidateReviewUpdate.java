package kakeibo.contexts.imports.mail.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** User-editable values applied during candidate review. */
public record CandidateReviewUpdate(
    BigDecimal amount,
    LocalDate transactionDate,
    String merchant,
    UUID accountId,
    UUID categoryId,
    String note) {}
