package kakeibo.contexts.imports.mail.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.Map;

/** Parsed provider transaction values ready for candidate creation. */
public record Parsed(
    String provider,
    String providerMessageType,
    String providerTransactionId,
    BigDecimal amount,
    Currency currency,
    OffsetDateTime occurredAt,
    LocalDate transactionDate,
    String merchant,
    String paymentMethod,
    Map<String, BigDecimal> fundingBreakdown,
    String note,
    String postingStatus)
    implements ProviderProcessingResult {}
