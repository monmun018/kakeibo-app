package kakeibo.contexts.imports.statement.domain;

import java.time.LocalDate;

/** Holds statement-level identity, currency, period, and source-title facts. */
public record StatementMetadata(
    String accountName,
    String accountLast4,
    String currency,
    LocalDate periodFrom,
    LocalDate periodTo,
    String sourceAppVersion,
    String rawTitle) {}
