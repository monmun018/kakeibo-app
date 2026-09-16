package kakeibo.contexts.imports.mail.application.port;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;

/** Read-model projection exposed for candidate review screens. */
public record CandidateView(
    UUID id,
    CandidateStatus status,
    long version,
    BigDecimal amount,
    LocalDate transactionDate,
    String merchant,
    UUID accountId,
    UUID categoryId,
    String note) {}
