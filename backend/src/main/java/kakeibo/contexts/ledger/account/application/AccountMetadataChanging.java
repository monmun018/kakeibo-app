package kakeibo.contexts.ledger.account.application;

import java.math.BigDecimal;
import java.util.UUID;

/** Synchronous economic metadata boundary before changing an account used by financial history. */
public record AccountMetadataChanging(
    UUID userId,
    UUID accountId,
    String previousType,
    String nextType,
    String previousCurrency,
    String nextCurrency,
    BigDecimal previousBaseline,
    BigDecimal nextBaseline) {}
