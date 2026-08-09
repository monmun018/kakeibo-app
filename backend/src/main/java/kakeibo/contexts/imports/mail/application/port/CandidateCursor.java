package kakeibo.contexts.imports.mail.application.port;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.UUID;

/** Opaque cursor components used to resume candidate history pagination. */
public record CandidateCursor(LocalDate transactionDate, OffsetDateTime createdAt, UUID id) {}
